package com.github.mikekwright.sip.softphone.testkit;

import com.github.mikekwright.sip.softphone.runtime.NettySessionExecutor;
import com.github.mikekwright.sip.softphone.runtime.media.AudioCodec;
import com.github.mikekwright.sip.softphone.runtime.media.MediaChannel;
import com.github.mikekwright.sip.softphone.runtime.media.Pcm;
import com.github.mikekwright.sip.softphone.runtime.media.RtpMediaChannel;
import com.github.mikekwright.sip.softphone.runtime.media.VoiceActivityDetector;
import com.github.mikekwright.sip.softphone.runtime.media.sdp.MediaOffer;
import com.github.mikekwright.sip.softphone.runtime.media.sdp.SessionDescription;
import com.github.mikekwright.sip.softphone.runtime.sip.jain.JainFactories;
import com.github.mikekwright.sip.softphone.runtime.sip.jain.RequestFactory;
import com.github.mikekwright.sip.softphone.runtime.sip.jain.SipAddress;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.util.concurrent.DefaultThreadFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sip.ClientTransaction;
import javax.sip.Dialog;
import javax.sip.DialogTerminatedEvent;
import javax.sip.IOExceptionEvent;
import javax.sip.ListeningPoint;
import javax.sip.RequestEvent;
import javax.sip.ResponseEvent;
import javax.sip.ServerTransaction;
import javax.sip.SipListener;
import javax.sip.SipProvider;
import javax.sip.SipStack;
import javax.sip.TimeoutEvent;
import javax.sip.TransactionTerminatedEvent;
import javax.sip.address.AddressFactory;
import javax.sip.header.AuthorizationHeader;
import javax.sip.header.CSeqHeader;
import javax.sip.header.CallIdHeader;
import javax.sip.header.ContactHeader;
import javax.sip.header.ContentTypeHeader;
import javax.sip.header.ExpiresHeader;
import javax.sip.header.HeaderFactory;
import javax.sip.header.ProxyAuthorizationHeader;
import javax.sip.header.ToHeader;
import javax.sip.header.WWWAuthenticateHeader;
import javax.sip.message.MessageFactory;
import javax.sip.message.Request;
import javax.sip.message.Response;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An in-process SIP peer for automated tests and the loopback profile (spec 014, WD-SIP-35).
 *
 * <p>As callee it rings and answers, rejects or never answers according to {@link PeerBehavior},
 * and echoes or plays audio over real RTP. As registrar it accepts REGISTER, optionally with a
 * digest challenge it verifies itself. As caller it places INVITEs to a softphone. Every message
 * it sends or receives is appended to {@link #messageLog()}, such as {@code "RECV INVITE"} or
 * {@code "SEND 180"}, so tests can assert the exchange. Uses JAIN SIP directly on purpose: the
 * peer must not share code paths with the adapter under test beyond message building.
 */
public final class SipTestPeer implements AutoCloseable {
    private final SipListener listener = new Listener();
    private static final Logger log = LoggerFactory.getLogger(SipTestPeer.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String address;
    private final SipStack stack;
    private final SipProvider provider;
    private final ListeningPoint listeningPoint;
    private final HeaderFactory headers;
    private final MessageFactory messages;
    private final AddressFactory addresses;
    private final RequestFactory requests;
    private final EventLoopGroup rtpLoops;
    private final ScheduledExecutorService timer;
    private final AtomicReference<PeerBehavior> behavior = new AtomicReference<>(PeerBehavior.answer());
    private final List<String> messageLog = new CopyOnWriteArrayList<>();
    private final Map<String, PeerCall> calls = new ConcurrentHashMap<>();
    private final List<PeerCall> callOrder = new CopyOnWriteArrayList<>();
    private final Map<String, String> bindings = new ConcurrentHashMap<>();
    private final AtomicInteger registerCount = new AtomicInteger();
    private volatile Credentials required;
    private final String nonce = HexFormat.of().formatHex(randomBytes(12));

    private record Credentials(String realm, String user, String password) {
    }

    private SipTestPeer(String address) {
        this.address = address;
        JainFactories f = new JainFactories();
        headers = f.headerFactory();
        messages = f.messageFactory();
        addresses = f.addressFactory();
        requests = new RequestFactory(messages, headers, addresses);
        Properties p = new Properties();
        p.setProperty("javax.sip.STACK_NAME", "test-peer-" + HexFormat.of().formatHex(randomBytes(4)));
        p.setProperty("gov.nist.javax.sip.REENTRANT_LISTENER", "true");
        stack = f.createSipStack(p);
        listeningPoint = f.createListeningPoint(stack, address, 0, "udp");
        provider = f.createSipProvider(stack, listeningPoint);
        try {
            provider.addSipListener(listener);
            stack.start();
        } catch (Exception e) {
            throw new IllegalStateException("cannot start test peer", e);
        }
        rtpLoops = new MultiThreadIoEventLoopGroup(1, new DefaultThreadFactory("test-peer-rtp", true),
                NioIoHandler.newFactory());
        timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "test-peer-timer");
            t.setDaemon(true);
            return t;
        });
    }

    /** Starts a peer on {@code 127.0.0.1} and a free port. */
    public static SipTestPeer start() {
        return start("127.0.0.1");
    }

    public static SipTestPeer start(String address) {
        return new SipTestPeer(address);
    }

    public String address() {
        return address;
    }

    public int port() {
        return listeningPoint.getPort();
    }

    /** {@code host:port}, for {@code sip.outbound-proxy} or {@code sip.registrar}. */
    public String hostPort() {
        return address + ":" + port();
    }

    /** Sets what the peer does with the next INVITEs. */
    public SipTestPeer behave(PeerBehavior next) {
        behavior.set(next);
        return this;
    }

    /** Challenges INVITE (407) and REGISTER (401) and verifies the digest response. */
    public SipTestPeer requireDigest(String realm, String user, String password) {
        required = new Credentials(realm, user, password);
        return this;
    }

    /** Every message sent and received, in order, as {@code "SEND 180"} or {@code "RECV BYE"}. */
    public List<String> messageLog() {
        return List.copyOf(messageLog);
    }

    /** Current registrations: address of record to contact URI. */
    public Map<String, String> bindings() {
        return Map.copyOf(bindings);
    }

    public int registerCount() {
        return registerCount.get();
    }

    /** Calls this peer has seen or placed, oldest first. */
    public List<PeerCall> calls() {
        return List.copyOf(callOrder);
    }

    /** Waits for the n-th call (1-based) to exist. */
    public PeerCall awaitCall(int n, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (callOrder.size() >= n) {
                return callOrder.get(n - 1);
            }
            sleep(10);
        }
        throw new AssertionError("no call #" + n + " within " + timeout + "; log " + messageLog());
    }

    // ---------------------------------------------------------------- one call as seen by the peer

    /** One call at the peer. */
    public final class PeerCall {
        private final String sipCallId;
        private final boolean inbound;
        private volatile ServerTransaction serverTx;
        private volatile Request invite;
        private volatile Dialog dialog;
        private volatile String toTag;
        private volatile MediaChannel media;
        private final List<short[]> received = new CopyOnWriteArrayList<>();
        private final StringBuilder dtmf = new StringBuilder();
        private final CompletableFuture<Void> answered = new CompletableFuture<>();
        private final CompletableFuture<String> ended = new CompletableFuture<>();
        private final ArrayDeque<short[]> outbound = new ArrayDeque<>();
        private final VoiceActivityDetector vad = VoiceActivityDetector.defaults();
        private final AtomicInteger utterances = new AtomicInteger();

        private PeerCall(String sipCallId, boolean inbound) {
            this.sipCallId = sipCallId;
            this.inbound = inbound;
        }

        /** True when the softphone called the peer. */
        public boolean fromSoftphone() {
            return inbound;
        }

        /** Completes when the call is answered (by the peer or the softphone). */
        public CompletableFuture<Void> answered() {
            return answered;
        }

        /** Completes with "BYE", "CANCEL" or "REJECTED" when the call ends. */
        public CompletableFuture<String> ended() {
            return ended;
        }

        /** Frames of audio received from the softphone. */
        public List<short[]> receivedAudio() {
            return List.copyOf(received);
        }

        /** Frames received that were not silence. */
        public long voicedFramesReceived() {
            return received.stream().filter(f -> VoiceActivityDetector.levelDbfs(f) > -40).count();
        }

        /** Utterances the peer heard from the softphone, by voice activity. */
        public int utterancesReceived() {
            return utterances.get();
        }

        public synchronized String dtmfReceived() {
            return dtmf.toString();
        }

        /** Queues audio to play to the softphone (8 kHz PCM). */
        public void play(short[] pcm) {
            synchronized (outbound) {
                for (short[] f : Pcm.frames(pcm)) {
                    outbound.add(f);
                }
            }
        }

        /** Sends RFC 4733 digits to the softphone. */
        public CompletableFuture<Void> sendDtmf(String digits) {
            return media.sendDtmf(digits);
        }

        /** Sends BYE (answered) or CANCEL (peer is the caller and not answered). */
        public void hangup() {
            try {
                if (answered.isDone() && dialog != null) {
                    Request bye = dialog.createRequest(Request.BYE);
                    ClientTransaction tx = provider.getNewClientTransaction(bye);
                    dialog.sendRequest(tx);
                    record("SEND BYE");
                } else if (!inbound && pendingInvite != null) {
                    Request cancel = pendingInvite.createCancel();
                    provider.getNewClientTransaction(cancel).sendRequest();
                    record("SEND CANCEL");
                }
            } catch (Exception e) {
                throw new IllegalStateException("cannot hang up", e);
            }
            end("BYE");
        }

        private volatile ClientTransaction pendingInvite;

        private void startMedia(MediaOffer.Negotiated negotiated, PeerBehavior b) {
            if (b.media() == PeerBehavior.Media.PLAY || b.media() == PeerBehavior.Media.PLAY_THEN_ECHO) {
                play(b.playback().orElse(new short[0]));
            }
            media.setSource(() -> {
                synchronized (outbound) {
                    return outbound.poll();
                }
            });
            media.start(negotiated, new MediaChannel.MediaListener() {
                @Override
                public void onAudio(short[] frame) {
                    received.add(frame);
                    if (vad.accept(frame) == VoiceActivityDetector.Change.STOPPED) {
                        utterances.incrementAndGet();
                    }
                    boolean echo = b.media() == PeerBehavior.Media.ECHO
                            || (b.media() == PeerBehavior.Media.PLAY_THEN_ECHO && playbackDone());
                    if (echo) {
                        synchronized (outbound) {
                            outbound.add(frame);
                        }
                    }
                }

                @Override
                public void onDtmf(char digit, int durationMillis) {
                    synchronized (PeerCall.this) {
                        dtmf.append(digit);
                    }
                }
            });
        }

        private boolean playbackDone() {
            synchronized (outbound) {
                if (outbound.isEmpty()) {
                    echoing = true;
                }
                return echoing;
            }
        }

        private boolean echoing;

        private void end(String how) {
            if (media != null) {
                media.close();
            }
            ended.complete(how);
        }
    }

    // ---------------------------------------------------------------- the peer as caller

    /**
     * Calls a softphone at {@code target} (for example {@code sip:softphone@127.0.0.1:5070}).
     * The returned call completes {@link PeerCall#answered()} when the softphone answers.
     */
    public PeerCall call(String target) {
        try {
            NettySessionExecutor executor = new NettySessionExecutor(rtpLoops.next());
            RtpMediaChannel media = RtpMediaChannel.open(executor.eventLoop(), executor, address, address, 20000, 20998,
                    List.of(AudioCodec.PCMU, AudioCodec.PCMA));
            String sdp = MediaOffer.offer(media.local(), "1", "1").encode();
            String callId = provider.getNewCallId().getCallId();
            Request invite = requests.createInvite(addresses.createURI(target), SipAddress.of("peer", hostPort()),
                    SipAddress.of("peer", hostPort()), callId, new RequestFactory.Via(address, port(), "udp"), sdp,
                    "sip-test-peer");
            PeerCall call = new PeerCall(callId, false);
            call.media = media;
            call.invite = invite;
            calls.put(callId, call);
            callOrder.add(call);
            ClientTransaction tx = provider.getNewClientTransaction(invite);
            call.pendingInvite = tx;
            call.dialog = tx.getDialog();
            tx.sendRequest();
            record("SEND INVITE");
            return call;
        } catch (Exception e) {
            throw new IllegalStateException("cannot place call to " + target, e);
        }
    }

    // ---------------------------------------------------------------- SipListener

    private void processRequest(RequestEvent event) {
        Request request = event.getRequest();
        record("RECV " + request.getMethod());
        try {
            switch (request.getMethod()) {
                case Request.INVITE -> onInvite(event);
                case Request.ACK -> { }
                case Request.BYE -> onBye(event);
                case Request.CANCEL -> onCancel(event);
                case Request.REGISTER -> onRegister(event);
                default -> respond(serverTx(event), request, Response.OK, null, null);
            }
        } catch (Exception e) {
            log.warn("test peer failed on {}", request.getMethod(), e);
        }
    }

    private void onInvite(RequestEvent event) throws Exception {
        Request request = event.getRequest();
        String callId = callId(request);
        ServerTransaction st = serverTx(event);
        if (calls.containsKey(callId) && ((ToHeader) request.getHeader(ToHeader.NAME)).getTag() != null) {
            respond(st, request, Response.OK, null, null);
            return;
        }
        if (!authorized(request, true)) {
            Response challenge = messages.createResponse(Response.PROXY_AUTHENTICATION_REQUIRED, request);
            challenge.addHeader(headers.createProxyAuthenticateHeader("Digest"));
            fillChallenge((WWWAuthenticateHeader) null, challenge, true);
            st.sendResponse(challenge);
            record("SEND 407");
            return;
        }
        PeerCall call = new PeerCall(callId, true);
        call.serverTx = st;
        call.invite = request;
        call.toTag = HexFormat.of().formatHex(randomBytes(6));
        calls.put(callId, call);
        callOrder.add(call);
        PeerBehavior b = behavior.get();
        respond(st, request, Response.RINGING, call.toTag, null);
        if (b.finalStatus().isEmpty()) {
            return;
        }
        int status = b.finalStatus().get();
        timer.schedule(() -> finalResponse(call, status, b), b.ringFor().toMillis(), TimeUnit.MILLISECONDS);
    }

    private void finalResponse(PeerCall call, int status, PeerBehavior b) {
        if (call.ended.isDone()) {
            return;
        }
        try {
            if (status != 200) {
                respond(call.serverTx, call.invite, status, call.toTag, null);
                call.end("REJECTED");
                return;
            }
            SessionDescription offer = SessionDescription.parse(new String(call.invite.getRawContent(),
                    StandardCharsets.UTF_8));
            NettySessionExecutor executor = new NettySessionExecutor(rtpLoops.next());
            call.media = RtpMediaChannel.open(executor.eventLoop(), executor, address, address, 20000, 20998,
                    List.of(AudioCodec.PCMU, AudioCodec.PCMA));
            MediaOffer.Answer answer = MediaOffer.answer(offer, call.media.local(), "2", "1");
            respond(call.serverTx, call.invite, Response.OK, call.toTag, answer.sdp().encode());
            call.dialog = call.serverTx.getDialog();
            call.startMedia(answer.media(), b);
            call.answered.complete(null);
            b.hangupAfter().ifPresent(d -> timer.schedule(call::hangup, d.toMillis(), TimeUnit.MILLISECONDS));
        } catch (Exception e) {
            log.warn("test peer could not answer", e);
        }
    }

    private void onBye(RequestEvent event) throws Exception {
        PeerCall call = calls.get(callId(event.getRequest()));
        respond(serverTx(event), event.getRequest(), Response.OK, null, null);
        if (call != null) {
            call.end("BYE");
        }
    }

    private void onCancel(RequestEvent event) throws Exception {
        PeerCall call = calls.get(callId(event.getRequest()));
        respond(serverTx(event), event.getRequest(), Response.OK, null, null);
        if (call != null && !call.answered.isDone()) {
            respond(call.serverTx, call.invite, Response.REQUEST_TERMINATED, call.toTag, null);
            call.end("CANCEL");
        }
    }

    private void onRegister(RequestEvent event) throws Exception {
        Request request = event.getRequest();
        ServerTransaction st = serverTx(event);
        if (!authorized(request, false)) {
            Response challenge = messages.createResponse(Response.UNAUTHORIZED, request);
            WWWAuthenticateHeader h = headers.createWWWAuthenticateHeader("Digest");
            fillChallenge(h, challenge, false);
            st.sendResponse(challenge);
            record("SEND 401");
            return;
        }
        registerCount.incrementAndGet();
        String aor = ((ToHeader) request.getHeader(ToHeader.NAME)).getAddress().getURI().toString();
        ExpiresHeader expires = (ExpiresHeader) request.getHeader(ExpiresHeader.NAME);
        ContactHeader contact = (ContactHeader) request.getHeader(ContactHeader.NAME);
        Response ok = messages.createResponse(Response.OK, request);
        if (expires != null && expires.getExpires() == 0) {
            bindings.remove(aor);
        } else if (contact != null) {
            bindings.put(aor, contact.getAddress().getURI().toString());
            ContactHeader granted = headers.createContactHeader(contact.getAddress());
            granted.setExpires(expires != null ? expires.getExpires() : 3600);
            ok.addHeader(granted);
        }
        st.sendResponse(ok);
        record("SEND 200");
    }

    private void processResponse(ResponseEvent event) {
        Response response = event.getResponse();
        record("RECV " + response.getStatusCode());
        CSeqHeader cseq = (CSeqHeader) response.getHeader(CSeqHeader.NAME);
        PeerCall call = calls.get(callId(response));
        if (call == null || !Request.INVITE.equals(cseq.getMethod())) {
            return;
        }
        int status = response.getStatusCode();
        try {
            if (status / 100 == 2) {
                Dialog d = event.getDialog();
                call.dialog = d;
                d.sendAck(d.createAck(cseq.getSeqNumber()));
                record("SEND ACK");
                if (!call.answered.isDone()) {
                    SessionDescription answer = SessionDescription.parse(new String(response.getRawContent(),
                            StandardCharsets.UTF_8));
                    MediaOffer.Negotiated n = MediaOffer.fromAnswer(answer, call.media.local());
                    call.startMedia(n, behavior.get());
                    call.answered.complete(null);
                }
            } else if (status >= 300) {
                call.end("REJECTED");
            }
        } catch (Exception e) {
            log.warn("test peer could not handle {}", status, e);
        }
    }

    private void processTimeout(TimeoutEvent timeoutEvent) {
        record("TIMEOUT");
    }

    private void processIOException(IOExceptionEvent exceptionEvent) {
    }

    private void processTransactionTerminated(TransactionTerminatedEvent transactionTerminatedEvent) {
    }

    private void processDialogTerminated(DialogTerminatedEvent dialogTerminatedEvent) {
    }

    // ---------------------------------------------------------------- digest (RFC 2617 / 3261 22.4)

    private void fillChallenge(WWWAuthenticateHeader www, Response response, boolean proxy) throws Exception {
        Credentials c = required;
        javax.sip.header.WWWAuthenticateHeader h = proxy
                ? (javax.sip.header.WWWAuthenticateHeader) response.getHeader("Proxy-Authenticate") : www;
        h.setRealm(c.realm());
        h.setNonce(nonce);
        h.setAlgorithm("MD5");
        h.setQop("auth");
        if (!proxy) {
            response.addHeader(h);
        }
    }

    private boolean authorized(Request request, boolean proxy) {
        Credentials c = required;
        if (c == null) {
            return true;
        }
        AuthorizationHeader auth = (AuthorizationHeader) request.getHeader(
                proxy ? ProxyAuthorizationHeader.NAME : AuthorizationHeader.NAME);
        if (auth == null || !c.user().equals(auth.getUsername()) || !c.realm().equals(auth.getRealm())
                || !nonce.equals(auth.getNonce())) {
            return false;
        }
        String ha1 = md5(c.user() + ":" + c.realm() + ":" + c.password());
        String ha2 = md5(request.getMethod() + ":" + auth.getURI());
        String expected = auth.getQop() != null
                ? md5(ha1 + ":" + nonce + ":" + String.format("%08x", auth.getNonceCount()) + ":" + auth.getCNonce()
                + ":" + auth.getQop() + ":" + ha2)
                : md5(ha1 + ":" + nonce + ":" + ha2);
        boolean ok = expected.equalsIgnoreCase(auth.getResponse());
        record(ok ? "AUTH OK" : "AUTH BAD");
        return ok;
    }

    private static String md5(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- helpers

    private ServerTransaction serverTx(RequestEvent event) throws Exception {
        ServerTransaction st = event.getServerTransaction();
        return st != null ? st : provider.getNewServerTransaction(event.getRequest());
    }

    private void respond(ServerTransaction st, Request request, int status, String toTag, String sdp) throws Exception {
        Response response = messages.createResponse(status, request);
        if (toTag != null) {
            ((ToHeader) response.getHeader(ToHeader.NAME)).setTag(toTag);
        }
        if (status / 100 == 2 && Request.INVITE.equals(request.getMethod())) {
            response.addHeader(headers.createContactHeader(addresses.createAddress(
                    requests.sipUri(SipAddress.of("peer", hostPort())))));
        }
        if (sdp != null) {
            ContentTypeHeader type = headers.createContentTypeHeader("application", "sdp");
            response.setContent(sdp, type);
        }
        st.sendResponse(response);
        record("SEND " + status);
    }

    private void record(String entry) {
        messageLog.add(entry);
        log.debug("peer {}", entry);
    }

    private static String callId(javax.sip.message.Message m) {
        return ((CallIdHeader) m.getHeader(CallIdHeader.NAME)).getCallId();
    }

    private static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        for (PeerCall c : callOrder) {
            if (c.media != null) {
                c.media.close();
            }
        }
        timer.shutdownNow();
        try {
            provider.removeSipListener(listener);
            stack.deleteSipProvider(provider);
            stack.deleteListeningPoint(listeningPoint);
        } catch (Exception e) {
            log.debug("peer cleanup", e);
        }
        stack.stop();
        rtpLoops.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
    }

    /** Waits for {@code f} or fails with the message log. */
    public <T> T await(CompletableFuture<T> f, Duration timeout) {
        try {
            return f.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            throw new AssertionError("timed out after " + timeout + "; log " + messageLog(), e);
        }
    }

    /** Keeps JAIN SIP types out of this class's public API, so users of the test kit need no JAIN on their classpath. */
    private final class Listener implements SipListener {
        @Override
        public void processRequest(RequestEvent event) {
            SipTestPeer.this.processRequest(event);
        }

        @Override
        public void processResponse(ResponseEvent event) {
            SipTestPeer.this.processResponse(event);
        }

        @Override
        public void processTimeout(TimeoutEvent event) {
            SipTestPeer.this.processTimeout(event);
        }

        @Override
        public void processIOException(IOExceptionEvent event) {
            SipTestPeer.this.processIOException(event);
        }

        @Override
        public void processTransactionTerminated(TransactionTerminatedEvent event) {
            SipTestPeer.this.processTransactionTerminated(event);
        }

        @Override
        public void processDialogTerminated(DialogTerminatedEvent event) {
            SipTestPeer.this.processDialogTerminated(event);
        }
    }
}
