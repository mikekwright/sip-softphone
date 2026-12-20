package com.github.mikekwright.sip.softphone.runtime.media;

import com.github.mikekwright.sip.softphone.runtime.SessionExecutor;
import com.github.mikekwright.sip.softphone.runtime.media.sdp.MediaOffer;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.EventLoop;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.socket.DatagramPacket;
import io.netty.channel.socket.nio.NioDatagramChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.DatagramChannel;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * RTP over a Netty UDP channel bound to the session's event loop (spec 005). Sends one packet
 * every 20 ms for the life of the call: audio from the frame source, silence when there is none,
 * or RFC 4733 telephone events while a DTMF digit is playing.
 *
 * <p>Inbound: packets from other sources than the negotiated remote are accepted (symmetric RTP
 * peers behind NAT change ports), packets older than the last played sequence are dropped, and
 * there is no jitter buffer beyond that.
 */
public final class RtpMediaChannel implements MediaChannel {
    private static final Logger log = LoggerFactory.getLogger(RtpMediaChannel.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int DTMF_DURATION_MS = 100;
    private static final int DTMF_GAP_MS = 60;

    private final SessionExecutor executor;
    private final Channel channel;
    private final MediaOffer.LocalMedia local;
    private final long ssrc = RANDOM.nextInt() & 0xFFFFFFFFL;

    private MediaOffer.Negotiated negotiated;
    private MediaListener listener;
    private FrameSource source;
    private SessionExecutor.Timer ticker;
    private int sequence = RANDOM.nextInt(0x10000);
    private long timestamp = RANDOM.nextInt() & 0xFFFFFFFFL;
    private boolean firstPacket = true;
    private boolean closed;
    private boolean remoteSeen;

    /** Queued digits; the future is set on the last digit of each sendDtmf call. */
    private record QueuedDigit(char digit, CompletableFuture<Void> doneWhenSent) {
    }

    private final ArrayDeque<QueuedDigit> dtmfQueue = new ArrayDeque<>();
    private DtmfPlayback dtmf;
    private int gapFrames;

    private int lastInboundSeq = -1;
    private long lastDtmfTimestamp = -1;
    // Written only on the event loop, read from anywhere.
    private volatile long packetsSent;
    private volatile long packetsReceived;
    private volatile long packetsLost;
    private volatile long packetsDiscarded;
    private volatile long dtmfSent;
    private volatile long dtmfReceived;

    private RtpMediaChannel(SessionExecutor executor, Channel channel, MediaOffer.LocalMedia local) {
        this.executor = executor;
        this.channel = channel;
        this.local = local;
    }

    /**
     * Binds an RTP socket on an even port in {@code [portMin, portMax]}.
     *
     * @param loop     the session's Netty event loop; {@code executor} must run on it
     * @param address    local address to bind
     * @param advertised address to put in our SDP (differs from {@code address} behind static NAT)
     */
    public static RtpMediaChannel open(EventLoop loop, SessionExecutor executor, String address, String advertised,
                                       int portMin, int portMax, List<AudioCodec> codecs) {
        Objects.requireNonNull(loop, "loop");
        int span = Math.max(1, (portMax - portMin) / 2 + 1);
        int start = RANDOM.nextInt(span);
        Exception last = null;
        for (int i = 0; i < span; i++) {
            int port = portMin + 2 * ((start + i) % span);
            if (port > portMax) {
                continue;
            }
            Holder holder = new Holder();
            // Bind synchronously with plain NIO, then hand the bound socket to Netty. A Netty bind
            // future cannot be awaited here because open() usually runs on this very event loop.
            DatagramChannel socket = null;
            try {
                socket = DatagramChannel.open();
                socket.bind(new InetSocketAddress(address, port));
                NioDatagramChannel ch = new NioDatagramChannel(socket);
                ch.pipeline().addLast(holder);
                loop.register(ch);
                RtpMediaChannel media = new RtpMediaChannel(executor, ch,
                        new MediaOffer.LocalMedia(advertised, port, codecs, MediaOffer.DEFAULT_DTMF_PAYLOAD_TYPE,
                                Pcm.FRAME_MILLIS));
                holder.target = media;
                log.debug("RTP bound on {}:{}", address, port);
                return media;
            } catch (IOException e) {
                last = e;
                closeQuietly(socket);
            }
        }
        throw new IllegalStateException("no free RTP port in " + portMin + "-" + portMax, last);
    }

    private static void closeQuietly(DatagramChannel socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // nothing to do
            }
        }
    }

    @Override
    public MediaOffer.LocalMedia local() {
        return local;
    }

    @Override
    public void start(MediaOffer.Negotiated negotiated, MediaListener listener) {
        executor.run(() -> {
            if (closed || this.negotiated != null) {
                return;
            }
            this.negotiated = negotiated;
            this.listener = listener;
            ticker = executor.scheduleAtFixedRate(this::tick, Duration.ofMillis(Pcm.FRAME_MILLIS));
            log.debug("RTP started to {} with {}", negotiated.remote(), negotiated.codecName());
        });
    }

    @Override
    public MediaStats stats() {
        return new MediaStats(packetsSent, packetsReceived, packetsLost, packetsDiscarded, dtmfSent, dtmfReceived);
    }

    @Override
    public void setSource(FrameSource source) {
        executor.run(() -> this.source = source);
    }

    @Override
    public CompletableFuture<Void> sendDtmf(String digits) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        for (char c : digits.toCharArray()) {
            if (!TelephoneEvent.isDigit(c)) {
                done.completeExceptionally(new IllegalArgumentException("not a DTMF digit: " + c));
                return done;
            }
        }
        executor.run(() -> {
            if (negotiated == null || negotiated.dtmfPayloadType().isEmpty()) {
                done.completeExceptionally(new IllegalStateException("remote did not negotiate telephone-event"));
                return;
            }
            if (closed) {
                done.completeExceptionally(new IllegalStateException("call ended"));
                return;
            }
            char[] chars = digits.toCharArray();
            for (int i = 0; i < chars.length; i++) {
                dtmfQueue.add(new QueuedDigit(chars[i], i == chars.length - 1 ? done : null));
            }
            if (chars.length == 0) {
                done.complete(null);
            }
        });
        return done;
    }

    private void tick() {
        if (closed) {
            return;
        }
        if (dtmf == null && gapFrames == 0 && !dtmfQueue.isEmpty()) {
            dtmf = new DtmfPlayback(dtmfQueue.poll(), timestamp);
        }
        if (dtmf != null) {
            sendDtmfFrame();
        } else {
            if (gapFrames > 0) {
                gapFrames--;
            }
            short[] frame = source != null ? source.nextFrame() : null;
            if (frame == null) {
                frame = new short[Pcm.FRAME_SAMPLES];
            }
            byte[] payload = negotiated.codec().encode(frame);
            send(new RtpPacket(firstPacket, negotiated.payloadType(), nextSequence(), timestamp, ssrc, payload));
            firstPacket = false;
        }
        timestamp = (timestamp + Pcm.FRAME_SAMPLES) & 0xFFFFFFFFL;
    }

    private void sendDtmfFrame() {
        int pt = negotiated.dtmfPayloadType().getAsInt();
        int event = TelephoneEvent.eventFor(dtmf.queued.digit());
        dtmf.elapsedSamples += Pcm.FRAME_SAMPLES;
        int durationSamples = DTMF_DURATION_MS * 8;
        boolean end = dtmf.elapsedSamples >= durationSamples;
        TelephoneEvent te = new TelephoneEvent(event, end, 10, dtmf.elapsedSamples);
        int repeats = end ? 3 : 1;
        for (int i = 0; i < repeats; i++) {
            send(new RtpPacket(dtmf.first, pt, nextSequence(), dtmf.startTimestamp, ssrc, te.encode()));
            dtmf.first = false;
        }
        if (end) {
            CompletableFuture<Void> done = dtmf.queued.doneWhenSent();
            dtmf = null;
            dtmfSent++;
            gapFrames = DTMF_GAP_MS / Pcm.FRAME_MILLIS;
            if (done != null) {
                done.complete(null);
            }
        }
    }

    private int nextSequence() {
        int s = sequence;
        sequence = (sequence + 1) & 0xFFFF;
        return s;
    }

    private void send(RtpPacket packet) {
        byte[] bytes = packet.encode();
        packetsSent++;
        channel.writeAndFlush(new DatagramPacket(Unpooled.wrappedBuffer(bytes), negotiated.remote()));
    }

    private void onDatagram(ByteBuf content) {
        if (closed || negotiated == null) {
            return;
        }
        byte[] data = new byte[content.readableBytes()];
        content.readBytes(data);
        RtpPacket p = RtpPacket.decode(data, data.length);
        if (p == null) {
            packetsDiscarded++;
            return;
        }
        if (!remoteSeen) {
            remoteSeen = true;
            listener.onRemoteMedia();
        }
        // One sequence space covers audio and telephone-event packets from the same source.
        if (lastInboundSeq >= 0) {
            int delta = (p.sequenceNumber() - lastInboundSeq) & 0xFFFF;
            if (delta == 0 || delta > 0x8000) {
                packetsDiscarded++;
                return; // duplicate or late
            }
            packetsLost += delta - 1;
        }
        lastInboundSeq = p.sequenceNumber();
        if (negotiated.dtmfPayloadType().isPresent() && p.payloadType() == negotiated.dtmfPayloadType().getAsInt()) {
            packetsReceived++;
            TelephoneEvent te = TelephoneEvent.decode(p.payload());
            if (te != null && te.end() && p.timestamp() != lastDtmfTimestamp) {
                lastDtmfTimestamp = p.timestamp();
                dtmfReceived++;
                listener.onDtmf(te.digit(), te.duration() / 8);
            }
            return;
        }
        if (p.payloadType() != negotiated.payloadType()) {
            packetsDiscarded++;
            return;
        }
        packetsReceived++;
        short[] pcm = negotiated.codec().decode(p.payload());
        listener.onAudio(pcm);
    }

    @Override
    public void close() {
        executor.run(() -> {
            if (closed) {
                return;
            }
            closed = true;
            if (ticker != null) {
                ticker.cancel();
            }
            if (dtmf != null && dtmf.queued.doneWhenSent() != null) {
                dtmf.queued.doneWhenSent().completeExceptionally(new IllegalStateException("call ended"));
            }
            for (QueuedDigit q : dtmfQueue) {
                if (q.doneWhenSent() != null) {
                    q.doneWhenSent().completeExceptionally(new IllegalStateException("call ended"));
                }
            }
            dtmfQueue.clear();
            channel.close();
        });
    }

    private static final class DtmfPlayback {
        final QueuedDigit queued;
        final long startTimestamp;
        int elapsedSamples;
        boolean first = true;

        DtmfPlayback(QueuedDigit queued, long startTimestamp) {
            this.queued = queued;
            this.startTimestamp = startTimestamp;
        }
    }

    private static final class Holder extends SimpleChannelInboundHandler<DatagramPacket> {
        volatile RtpMediaChannel target;

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, DatagramPacket msg) {
            RtpMediaChannel t = target;
            if (t != null) {
                t.onDatagram(msg.content());
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            log.debug("RTP channel error", cause);
        }
    }
}
