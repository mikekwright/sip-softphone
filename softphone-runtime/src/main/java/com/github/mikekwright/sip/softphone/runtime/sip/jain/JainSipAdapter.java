package com.github.mikekwright.sip.softphone.runtime.sip.jain;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;
import com.github.mikekwright.sip.softphone.core.call.CallId;
import com.github.mikekwright.sip.softphone.runtime.config.Secret;
import com.github.mikekwright.sip.softphone.runtime.sip.SipAdapter;
import com.github.mikekwright.sip.softphone.runtime.sip.SipAdapterListener;
import com.github.mikekwright.sip.softphone.runtime.sip.SipCallListener;
import gov.nist.javax.sip.SipStackExt;
import gov.nist.javax.sip.clientauthutils.AccountManager;
import gov.nist.javax.sip.clientauthutils.AuthenticationHelper;
import gov.nist.javax.sip.clientauthutils.UserCredentials;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import javax.sip.ClientTransaction;
import javax.sip.Dialog;
import javax.sip.DialogTerminatedEvent;
import javax.sip.IOExceptionEvent;
import javax.sip.ListeningPoint;
import javax.sip.RequestEvent;
import javax.sip.ResponseEvent;
import javax.sip.ServerTransaction;
import javax.sip.SipException;
import javax.sip.SipListener;
import javax.sip.SipProvider;
import javax.sip.SipStack;
import javax.sip.TimeoutEvent;
import javax.sip.Transaction;
import javax.sip.TransactionTerminatedEvent;
import javax.sip.address.Address;
import javax.sip.address.AddressFactory;
import javax.sip.address.SipURI;
import javax.sip.address.URI;
import javax.sip.header.CSeqHeader;
import javax.sip.header.CallIdHeader;
import javax.sip.header.ContactHeader;
import javax.sip.header.ContentTypeHeader;
import javax.sip.header.ExpiresHeader;
import javax.sip.header.FromHeader;
import javax.sip.header.HeaderFactory;
import javax.sip.header.ToHeader;
import javax.sip.message.MessageFactory;
import javax.sip.message.Request;
import javax.sip.message.Response;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * {@link SipAdapter} on the JAIN SIP reference implementation (specs 004, WD-SIP-22, WD-SIP-23).
 *
 * <p>Handles: outbound INVITE with provisional and final responses, ACK, CANCEL (deferred until
 * a provisional response as RFC 3261 section 9.1 requires), BYE in both directions, inbound
 * INVITE with 180 and 200, inbound CANCEL, OPTIONS keep-alives, 401/407 digest challenges on
 * INVITE, BYE and REGISTER, and registration refresh before expiry.
 */
public final class JainSipAdapter implements SipAdapter, SipListener {
    private static final Logger log = LoggerFactory.getLogger(JainSipAdapter.class);
    private static final int MAX_AUTH_ATTEMPTS = 2;
    private static final Duration REGISTER_RETRY = Duration.ofSeconds(60);

    /** Settings the adapter needs, mapped from the softphone configuration. */
    public record Settings(String localAddress, int localPort, String transport, String user, String domain,
                           Optional<String> displayName, String authUser, Optional<Secret> password,
                           boolean register, String registrar, Optional<String> outboundProxy,
                           Duration registerExpires, String userAgent, boolean sipTrace) {
    }

    private final Settings settings;
    private final JainFactories factories = new JainFactories();
    private final HeaderFactory headerFactory;
    private final MessageFactory messageFactory;
    private final AddressFactory addressFactory;
    private final RequestFactory requests;
    private final ScheduledExecutorService timer;
    private final Map<CallId, Leg> legs = new ConcurrentHashMap<>();
    private final Map<String, Leg> legsBySipCallId = new ConcurrentHashMap<>();

    private SipStack stack;
    private SipProvider provider;
    private ListeningPoint listeningPoint;
    private AuthenticationHelper auth;
    private SipAdapterListener listener;
    private volatile boolean closed;

    // Registration state, guarded by this.
    private RegistrationStatus registration;
    private String registerCallId;
    private long registerCseq = 1;
    private int registerAuthAttempts;
    private CompletableFuture<RegistrationStatus> registerResult;
    private ScheduledFuture<?> registerRefresh;
    private boolean unregistering;

    public JainSipAdapter(Settings settings) {
        this.settings = settings;
        this.headerFactory = factories.headerFactory();
        this.messageFactory = factories.messageFactory();
        this.addressFactory = factories.addressFactory();
        this.requests = new RequestFactory(messageFactory, headerFactory, addressFactory);
        this.registration = settings.register()
                ? new RegistrationStatus(RegistrationStatus.State.UNREGISTERED, Optional.of(settings.registrar()),
                Optional.empty(), Optional.empty())
                : RegistrationStatus.disabled();
        this.timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "sip-adapter-timer");
            t.setDaemon(true);
            return t;
        });
    }

    /** Per-call signalling state. Guarded by the adapter's lock. */
    private static final class Leg {
        final CallId id;
        final boolean outbound;
        final SipCallListener listener;
        final String sipCallId;
        ClientTransaction inviteTx;
        ServerTransaction inviteServerTx;
        Request inviteRequest;
        Dialog dialog;
        String localTag;
        String localSdp;
        boolean provisional;
        boolean answered;
        boolean hangupRequested;
        boolean cancelSent;
        boolean finished;
        int authAttempts;

        Leg(CallId id, boolean outbound, SipCallListener listener, String sipCallId) {
            this.id = id;
            this.outbound = outbound;
            this.listener = listener;
            this.sipCallId = sipCallId;
        }
    }

    @Override
    public synchronized void start(SipAdapterListener adapterListener) {
        if (stack != null) {
            throw new IllegalStateException("already started");
        }
        this.listener = adapterListener;
        Properties p = new Properties();
        p.setProperty("javax.sip.STACK_NAME", "softphone-" + HexFormat.of().formatHex(new byte[]{
                (byte) System.identityHashCode(this), (byte) (System.nanoTime() >> 8), (byte) System.nanoTime()}));
        settings.outboundProxy().ifPresent(proxy ->
                p.setProperty("javax.sip.OUTBOUND_PROXY", withPort(proxy) + "/" + settings.transport()));
        p.setProperty(Slf4jServerLogger.TRACE_PROPERTY, Boolean.toString(settings.sipTrace()));
        // Hand each request and response to the listener on its own stack thread.
        p.setProperty("gov.nist.javax.sip.REENTRANT_LISTENER", "true");
        p.setProperty("gov.nist.javax.sip.THREAD_POOL_SIZE", "4");
        stack = factories.createSipStack(p);
        listeningPoint = factories.createListeningPoint(stack, settings.localAddress(), settings.localPort(),
                settings.transport());
        provider = factories.createSipProvider(stack, listeningPoint);
        try {
            provider.addSipListener(this);
            stack.start();
        } catch (Exception e) {
            throw new SipStackException("cannot start SIP stack", e);
        }
        auth = ((SipStackExt) stack).getAuthenticationHelper(new Credentials(), headerFactory);
        log.info("SIP listening on {}:{}/{}", settings.localAddress(), listeningPoint.getPort(), settings.transport());
    }

    private static String withPort(String hostPort) {
        return hostPort.matches(".*:\\d+$") ? hostPort : hostPort + ":5060";
    }

    @Override
    public String localAddress() {
        return settings.localAddress();
    }

    @Override
    public synchronized int localPort() {
        return listeningPoint.getPort();
    }

    private RequestFactory.Via via() {
        return new RequestFactory.Via(settings.localAddress(), localPort(), settings.transport());
    }

    private SipAddress contact() {
        return SipAddress.of(settings.user(), settings.localAddress() + ":" + localPort());
    }

    private SipAddress fromIdentity() {
        return new SipAddress(settings.user(), settings.domain(), settings.displayName());
    }

    // ---------------------------------------------------------------- outbound calls

    @Override
    public synchronized void invite(CallId id, String destination, String sdpOffer, SipCallListener callListener) {
        requireStarted();
        URI target = requests.targetUri(destination, settings.domain());
        String sipCallId = provider.getNewCallId().getCallId();
        Leg leg = new Leg(id, true, callListener, sipCallId);
        leg.localSdp = sdpOffer;
        Request invite = requests.createInvite(target, fromIdentity(), contact(), sipCallId, via(), sdpOffer,
                settings.userAgent());
        leg.inviteRequest = invite;
        legs.put(id, leg);
        legsBySipCallId.put(sipCallId, leg);
        withCall(id, () -> {
            try {
                ClientTransaction tx = provider.getNewClientTransaction(invite);
                leg.inviteTx = tx;
                leg.dialog = tx.getDialog();
                tx.sendRequest();
                log.info("INVITE sent to {}", target);
            } catch (SipException e) {
                fail(leg, "cannot send INVITE: " + e.getMessage());
            }
        });
    }

    @Override
    public synchronized void hangup(CallId id) {
        Leg leg = legs.get(id);
        if (leg == null || leg.finished) {
            return;
        }
        withCall(id, () -> {
            leg.hangupRequested = true;
            if (leg.answered) {
                sendBye(leg);
            } else if (leg.outbound) {
                if (leg.provisional) {
                    sendCancel(leg);
                } else {
                    log.debug("CANCEL deferred until a provisional response arrives");
                }
            } else {
                respond(leg.inviteServerTx, leg.inviteRequest, Response.DECLINE, leg.localTag, null);
                finish(leg);
                leg.listener.onTerminated();
            }
        });
    }

    private void sendCancel(Leg leg) {
        if (leg.cancelSent) {
            return;
        }
        leg.cancelSent = true;
        try {
            Request cancel = leg.inviteTx.createCancel();
            provider.getNewClientTransaction(cancel).sendRequest();
            log.info("CANCEL sent");
        } catch (SipException e) {
            fail(leg, "cannot send CANCEL: " + e.getMessage());
        }
    }

    private void sendBye(Leg leg) {
        try {
            Request bye = leg.dialog.createRequest(Request.BYE);
            ClientTransaction tx = provider.getNewClientTransaction(bye);
            leg.dialog.sendRequest(tx);
            log.info("BYE sent");
        } catch (SipException e) {
            log.warn("cannot send BYE, treating call as ended: {}", e.getMessage());
            finish(leg);
            leg.listener.onTerminated();
        }
    }

    // ---------------------------------------------------------------- inbound calls

    @Override
    public synchronized void answer(CallId id, String sdpAnswer) {
        Leg leg = legs.get(id);
        if (leg == null || leg.outbound || leg.answered || leg.finished) {
            throw new IllegalStateException("no ringing inbound call " + id);
        }
        withCall(id, () -> {
            leg.localSdp = sdpAnswer;
            respond(leg.inviteServerTx, leg.inviteRequest, Response.OK, leg.localTag, sdpAnswer);
            leg.answered = true;
            leg.dialog = leg.inviteServerTx.getDialog();
            log.info("inbound call answered");
        });
    }

    private void onInvite(RequestEvent event) {
        Request request = event.getRequest();
        String sipCallId = callIdOf(request);
        Leg existing = legsBySipCallId.get(sipCallId);
        ServerTransaction st = serverTransaction(event);
        if (existing != null) {
            // Re-INVITE (session refresh or hold from the remote): keep our media as it is.
            withCall(existing.id, () -> {
                if (existing.localSdp != null) {
                    respond(st, request, Response.OK, null, existing.localSdp);
                } else {
                    respond(st, request, Response.REQUEST_PENDING, null, null);
                }
            });
            return;
        }
        if (st == null) {
            return;
        }
        CallId id = CallId.random();
        Optional<String> sdp = body(request);
        FromHeader from = (FromHeader) request.getHeader(FromHeader.NAME);
        String caller = from.getAddress().toString();
        Optional<SipCallListener> accepted = listener.onIncomingCall(id, caller, sdp);
        if (accepted.isEmpty()) {
            respond(st, request, Response.BUSY_HERE, RequestFactory.newTag(), null);
            return;
        }
        Leg real = new Leg(id, false, accepted.get(), sipCallId);
        real.inviteServerTx = st;
        real.inviteRequest = request;
        real.localTag = RequestFactory.newTag();
        real.provisional = true;
        legs.put(id, real);
        legsBySipCallId.put(sipCallId, real);
        withCall(id, () -> {
            respond(st, request, Response.RINGING, real.localTag, null);
            log.info("incoming call from {}", caller);
        });
    }

    private void onBye(RequestEvent event) {
        Request request = event.getRequest();
        Leg leg = legsBySipCallId.get(callIdOf(request));
        ServerTransaction st = serverTransaction(event);
        respond(st, request, leg == null ? Response.CALL_OR_TRANSACTION_DOES_NOT_EXIST : Response.OK, null, null);
        if (leg != null && !leg.finished) {
            withCall(leg.id, () -> {
                log.info("BYE received");
                finish(leg);
                leg.listener.onRemoteHangup();
            });
        }
    }

    private void onCancel(RequestEvent event) {
        Request request = event.getRequest();
        Leg leg = legsBySipCallId.get(callIdOf(request));
        ServerTransaction st = serverTransaction(event);
        respond(st, request, leg == null ? Response.CALL_OR_TRANSACTION_DOES_NOT_EXIST : Response.OK, null, null);
        if (leg != null && !leg.outbound && !leg.answered && !leg.finished) {
            withCall(leg.id, () -> {
                respond(leg.inviteServerTx, leg.inviteRequest, Response.REQUEST_TERMINATED, leg.localTag, null);
                log.info("caller cancelled");
                finish(leg);
                leg.listener.onRemoteHangup();
            });
        }
    }

    // ---------------------------------------------------------------- SipListener

    @Override
    public void processRequest(RequestEvent event) {
        if (closed) {
            return;
        }
        String method = event.getRequest().getMethod();
        synchronized (this) {
            switch (method) {
                case Request.INVITE -> onInvite(event);
                case Request.ACK -> log.debug("ACK received");
                case Request.BYE -> onBye(event);
                case Request.CANCEL -> onCancel(event);
                case Request.OPTIONS -> respond(serverTransaction(event), event.getRequest(), Response.OK, null, null);
                default -> respond(serverTransaction(event), event.getRequest(), Response.NOT_IMPLEMENTED, null, null);
            }
        }
    }

    @Override
    public void processResponse(ResponseEvent event) {
        if (closed && !unregistering) {
            return;
        }
        Response response = event.getResponse();
        CSeqHeader cseq = (CSeqHeader) response.getHeader(CSeqHeader.NAME);
        String method = cseq.getMethod();
        synchronized (this) {
            if (Request.REGISTER.equals(method)) {
                onRegisterResponse(event);
                return;
            }
            Leg leg = legsBySipCallId.get(callIdOf(response));
            if (leg == null) {
                reAckStray2xx(event, cseq);
                return;
            }
            withCall(leg.id, () -> {
                switch (method) {
                    case Request.INVITE -> onInviteResponse(leg, event, cseq);
                    case Request.BYE -> onByeResponse(leg, event);
                    default -> log.debug("{} response {}", method, response.getStatusCode());
                }
            });
        }
    }

    private void reAckStray2xx(ResponseEvent event, CSeqHeader cseq) {
        int status = event.getResponse().getStatusCode();
        if (Request.INVITE.equals(cseq.getMethod()) && status / 100 == 2 && event.getDialog() != null) {
            try {
                Dialog d = event.getDialog();
                d.sendAck(d.createAck(cseq.getSeqNumber()));
            } catch (Exception e) {
                log.debug("cannot ACK retransmitted 2xx", e);
            }
        }
    }

    private void onInviteResponse(Leg leg, ResponseEvent event, CSeqHeader cseq) {
        Response response = event.getResponse();
        int status = response.getStatusCode();
        if (leg.finished) {
            if (status / 100 == 2) {
                ackAndBye(event, cseq);
            }
            return;
        }
        if (status < 200) {
            leg.provisional = true;
            if (leg.hangupRequested) {
                sendCancel(leg);
                return;
            }
            if (status > 100) {
                leg.listener.onProgress(status, body(response));
            }
            return;
        }
        if (status < 300) {
            Dialog dialog = event.getDialog() != null ? event.getDialog() : event.getClientTransaction().getDialog();
            leg.dialog = dialog;
            try {
                dialog.sendAck(dialog.createAck(cseq.getSeqNumber()));
            } catch (Exception e) {
                fail(leg, "cannot send ACK: " + e.getMessage());
                return;
            }
            if (leg.answered) {
                return; // retransmitted 200, ACK resent above
            }
            leg.answered = true;
            if (leg.hangupRequested) {
                // 200 crossed our CANCEL: the call is up, so end it with BYE.
                sendBye(leg);
                return;
            }
            Optional<String> sdp = body(response);
            if (sdp.isEmpty()) {
                sendBye(leg);
                fail(leg, "answer had no SDP");
                return;
            }
            log.info("call answered");
            leg.listener.onAnswered(sdp.get());
            return;
        }
        if ((status == 401 || status == 407) && retryWithCredentials(leg, event)) {
            return;
        }
        log.info("INVITE rejected: {} {}", status, response.getReasonPhrase());
        finish(leg);
        leg.listener.onRejected(status, response.getReasonPhrase());
    }

    private boolean retryWithCredentials(Leg leg, ResponseEvent event) {
        if (settings.password().isEmpty() || leg.authAttempts >= MAX_AUTH_ATTEMPTS || leg.hangupRequested) {
            return false;
        }
        leg.authAttempts++;
        try {
            ClientTransaction retry = auth.handleChallenge(event.getResponse(), event.getClientTransaction(), provider, 5);
            leg.inviteTx = retry;
            leg.inviteRequest = retry.getRequest();
            leg.provisional = false;
            leg.dialog = retry.getDialog();
            retry.sendRequest();
            log.info("INVITE resent with credentials");
            return true;
        } catch (SipException | RuntimeException e) {
            log.warn("cannot answer digest challenge: {}", e.getMessage());
            return false;
        }
    }

    private void ackAndBye(ResponseEvent event, CSeqHeader cseq) {
        try {
            Dialog d = event.getDialog();
            d.sendAck(d.createAck(cseq.getSeqNumber()));
            Request bye = d.createRequest(Request.BYE);
            d.sendRequest(provider.getNewClientTransaction(bye));
        } catch (Exception e) {
            log.debug("cannot tear down late answer", e);
        }
    }

    private void onByeResponse(Leg leg, ResponseEvent event) {
        int status = event.getResponse().getStatusCode();
        if (status == 401 || status == 407) {
            try {
                if (settings.password().isPresent() && leg.authAttempts++ < MAX_AUTH_ATTEMPTS) {
                    ClientTransaction retry = auth.handleChallenge(event.getResponse(), event.getClientTransaction(),
                            provider, 5);
                    leg.dialog.sendRequest(retry);
                    return;
                }
            } catch (SipException e) {
                log.debug("cannot authenticate BYE", e);
            }
        }
        if (status >= 200 && !leg.finished) {
            finish(leg);
            leg.listener.onTerminated();
        }
    }

    @Override
    public void processTimeout(TimeoutEvent event) {
        Transaction tx = event.isServerTransaction() ? event.getServerTransaction() : event.getClientTransaction();
        if (tx == null) {
            return;
        }
        Request request = tx.getRequest();
        synchronized (this) {
            if (Request.REGISTER.equals(request.getMethod())) {
                registrationFailed("registrar did not answer");
                return;
            }
            Leg leg = legsBySipCallId.get(callIdOf(request));
            if (leg == null || leg.finished) {
                return;
            }
            withCall(leg.id, () -> {
                if (Request.BYE.equals(request.getMethod())) {
                    finish(leg);
                    leg.listener.onTerminated();
                } else if (Request.INVITE.equals(request.getMethod())) {
                    fail(leg, "no response to INVITE");
                }
            });
        }
    }

    @Override
    public void processIOException(IOExceptionEvent event) {
        log.warn("SIP transport error towards {}:{}/{}", event.getHost(), event.getPort(), event.getTransport());
    }

    @Override
    public void processTransactionTerminated(TransactionTerminatedEvent event) {
        // Nothing to clean up: legs end through responses, requests and timeouts.
    }

    @Override
    public void processDialogTerminated(DialogTerminatedEvent event) {
        // Dialog state is driven by BYE and final responses.
    }

    // ---------------------------------------------------------------- registration

    @Override
    public synchronized CompletableFuture<RegistrationStatus> register() {
        if (!settings.register()) {
            return CompletableFuture.completedFuture(registration);
        }
        requireStarted();
        if (registerResult != null && !registerResult.isDone()) {
            return registerResult;
        }
        registerResult = new CompletableFuture<>();
        registerAuthAttempts = 0;
        sendRegister((int) settings.registerExpires().toSeconds());
        updateRegistration(RegistrationStatus.State.REGISTERING, Optional.empty(), Optional.empty());
        return registerResult;
    }

    @Override
    public synchronized RegistrationStatus registration() {
        return registration;
    }

    private void sendRegister(int expires) {
        try {
            if (registerCallId == null) {
                registerCallId = provider.getNewCallId().getCallId();
            }
            SipURI registrar = requests.sipUri(SipAddress.of("", settings.registrar()));
            Request request = requests.createRegister(registrar, SipAddress.of(settings.user(), settings.domain()),
                    contact(), registerCallId, registerCseq++, via(), expires, settings.userAgent());
            provider.getNewClientTransaction(request).sendRequest();
            log.info("REGISTER sent to {} (expires {})", settings.registrar(), expires);
        } catch (ParseException | SipException | RuntimeException e) {
            registrationFailed("cannot send REGISTER: " + e.getMessage());
        }
    }

    private void onRegisterResponse(ResponseEvent event) {
        Response response = event.getResponse();
        int status = response.getStatusCode();
        if (status < 200) {
            return;
        }
        if (status == 401 || status == 407) {
            if (settings.password().isPresent() && registerAuthAttempts < MAX_AUTH_ATTEMPTS) {
                registerAuthAttempts++;
                try {
                    ClientTransaction retry = auth.handleChallenge(response, event.getClientTransaction(), provider, 5);
                    registerCseq = ((CSeqHeader) retry.getRequest().getHeader(CSeqHeader.NAME)).getSeqNumber() + 1;
                    retry.sendRequest();
                    return;
                } catch (SipException | RuntimeException e) {
                    registrationFailed("cannot answer registrar challenge: " + e.getMessage());
                    return;
                }
            }
            registrationFailed("registrar rejected the credentials (" + status + ")");
            return;
        }
        if (unregistering) {
            updateRegistration(RegistrationStatus.State.UNREGISTERED, Optional.empty(), Optional.empty());
            notifyAll();
            return;
        }
        if (status >= 300) {
            registrationFailed("registrar answered " + status + " " + response.getReasonPhrase());
            return;
        }
        registerAuthAttempts = 0;
        int expires = grantedExpires(response);
        Instant expiresAt = Instant.now().plusSeconds(expires);
        updateRegistration(RegistrationStatus.State.REGISTERED, Optional.of(expiresAt), Optional.empty());
        long refreshIn = Math.max(5, Math.min((long) (expires * 0.8), expires - 30L));
        scheduleRegister(Duration.ofSeconds(refreshIn));
        if (registerResult != null) {
            registerResult.complete(registration);
        }
    }

    private int grantedExpires(Response response) {
        String ours = contact().user() + "@" + settings.localAddress();
        for (var it = response.getHeaders(ContactHeader.NAME); it.hasNext(); ) {
            ContactHeader c = (ContactHeader) it.next();
            if (c.getAddress().getURI().toString().contains(ours) && c.getExpires() >= 0) {
                return c.getExpires();
            }
        }
        ExpiresHeader e = (ExpiresHeader) response.getHeader(ExpiresHeader.NAME);
        return e != null ? e.getExpires() : (int) settings.registerExpires().toSeconds();
    }

    private void registrationFailed(String detail) {
        log.warn("registration failed: {}", detail);
        updateRegistration(RegistrationStatus.State.FAILED, Optional.empty(), Optional.of(detail));
        if (registerResult != null) {
            registerResult.complete(registration);
        }
        if (!closed) {
            scheduleRegister(REGISTER_RETRY);
        }
    }

    private void scheduleRegister(Duration delay) {
        if (registerRefresh != null) {
            registerRefresh.cancel(false);
        }
        registerRefresh = timer.schedule(() -> {
            synchronized (this) {
                if (!closed) {
                    registerAuthAttempts = 0;
                    sendRegister((int) settings.registerExpires().toSeconds());
                }
            }
        }, delay.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void updateRegistration(RegistrationStatus.State state, Optional<Instant> expiresAt, Optional<String> detail) {
        registration = new RegistrationStatus(state, Optional.of(settings.registrar()), expiresAt, detail);
        SipAdapterListener l = listener;
        if (l != null) {
            l.onRegistration(registration);
        }
    }

    // ---------------------------------------------------------------- shutdown

    @Override
    public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            if (registerRefresh != null) {
                registerRefresh.cancel(false);
            }
            for (Leg leg : legs.values()) {
                if (!leg.finished) {
                    try {
                        if (leg.answered) {
                            sendBye(leg);
                        } else if (leg.outbound && leg.provisional) {
                            sendCancel(leg);
                        } else if (!leg.outbound) {
                            respond(leg.inviteServerTx, leg.inviteRequest, Response.DECLINE, leg.localTag, null);
                        }
                    } catch (RuntimeException e) {
                        log.debug("teardown failed", e);
                    }
                    finish(leg);
                }
            }
            if (stack != null && registration.state() == RegistrationStatus.State.REGISTERED) {
                unregistering = true;
                sendRegister(0);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (registration.state() == RegistrationStatus.State.REGISTERED && System.nanoTime() < deadline) {
                    try {
                        wait(Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        timer.shutdownNow();
        if (stack != null) {
            try {
                provider.removeSipListener(this);
                stack.deleteSipProvider(provider);
                stack.deleteListeningPoint(listeningPoint);
            } catch (Exception e) {
                log.debug("error releasing SIP provider", e);
            }
            stack.stop();
            log.info("SIP stack stopped");
        }
    }

    // ---------------------------------------------------------------- helpers

    private void requireStarted() {
        if (stack == null || closed) {
            throw new IllegalStateException("SIP adapter is not running");
        }
    }

    private void fail(Leg leg, String detail) {
        log.warn("call failed: {}", detail);
        if (!leg.finished) {
            finish(leg);
            leg.listener.onFailure(detail);
        }
    }

    private void finish(Leg leg) {
        leg.finished = true;
        legs.remove(leg.id);
        // Keep the Call-ID mapping briefly so late retransmissions are recognised and absorbed.
        timer.schedule(() -> legsBySipCallId.remove(leg.sipCallId, leg), 32, TimeUnit.SECONDS);
    }

    private ServerTransaction serverTransaction(RequestEvent event) {
        ServerTransaction st = event.getServerTransaction();
        if (st != null) {
            return st;
        }
        try {
            return provider.getNewServerTransaction(event.getRequest());
        } catch (Exception e) {
            log.debug("no server transaction for {}: {}", event.getRequest().getMethod(), e.getMessage());
            return null;
        }
    }

    private void respond(ServerTransaction st, Request request, int status, String toTag, String sdp) {
        try {
            Response response = messageFactory.createResponse(status, request);
            if (toTag != null) {
                ToHeader to = (ToHeader) response.getHeader(ToHeader.NAME);
                if (to.getTag() == null) {
                    to.setTag(toTag);
                }
            }
            if (status / 100 == 2 && Request.INVITE.equals(request.getMethod())) {
                Address contactAddress = addressFactory.createAddress(requests.sipUri(contact()));
                response.addHeader(headerFactory.createContactHeader(contactAddress));
            }
            if (sdp != null) {
                ContentTypeHeader type = headerFactory.createContentTypeHeader("application", "sdp");
                response.setContent(sdp, type);
            }
            if (st != null) {
                st.sendResponse(response);
            } else {
                provider.sendResponse(response);
            }
        } catch (Exception e) {
            log.warn("cannot send {} response to {}: {}", status, request.getMethod(), e.getMessage());
        }
    }

    private static String callIdOf(javax.sip.message.Message message) {
        return ((CallIdHeader) message.getHeader(CallIdHeader.NAME)).getCallId();
    }

    private static Optional<String> body(javax.sip.message.Message message) {
        byte[] raw = message.getRawContent();
        if (raw == null || raw.length == 0) {
            return Optional.empty();
        }
        return Optional.of(new String(raw, StandardCharsets.UTF_8));
    }

    /** Runs with the call id in the logging context (spec 015). */
    private static void withCall(CallId id, Runnable r) {
        try (var ignored = MDC.putCloseable("callId", id.value())) {
            r.run();
        }
    }

    private final class Credentials implements AccountManager {
        @Override
        public UserCredentials getCredentials(ClientTransaction challengedTransaction, String realm) {
            return new UserCredentials() {
                @Override
                public String getUserName() {
                    return settings.authUser();
                }

                @Override
                public String getPassword() {
                    return settings.password().map(Secret::reveal).orElse("");
                }

                @Override
                public String getSipDomain() {
                    return realm;
                }
            };
        }
    }
}
