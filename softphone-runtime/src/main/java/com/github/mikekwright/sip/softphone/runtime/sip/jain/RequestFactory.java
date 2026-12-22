package com.github.mikekwright.sip.softphone.runtime.sip.jain;

import javax.sip.InvalidArgumentException;
import javax.sip.address.Address;
import javax.sip.address.AddressFactory;
import javax.sip.address.SipURI;
import javax.sip.address.URI;
import javax.sip.header.CSeqHeader;
import javax.sip.header.CallIdHeader;
import javax.sip.header.ContactHeader;
import javax.sip.header.ContentTypeHeader;
import javax.sip.header.FromHeader;
import javax.sip.header.HeaderFactory;
import javax.sip.header.MaxForwardsHeader;
import javax.sip.header.ToHeader;
import javax.sip.header.ViaHeader;
import javax.sip.message.MessageFactory;
import javax.sip.message.Request;
import java.security.SecureRandom;
import java.text.ParseException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * Builds out-of-dialog requests (WD-SIP-20). Fixes the legacy {@code createInitialInviteRequest}:
 * failures throw instead of returning null, the From header always has a fresh tag, the To header
 * never has one, the Via branch is generated with the RFC 3261 magic cookie, and the SDP offer is
 * attached as the body with its Content-Type.
 */
public final class RequestFactory {
    /** RFC 3261 section 8.1.1.7. */
    public static final String BRANCH_MAGIC_COOKIE = "z9hG4bK";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final MessageFactory messageFactory;
    private final HeaderFactory headerFactory;
    private final AddressFactory addressFactory;

    public RequestFactory(MessageFactory messageFactory, HeaderFactory headerFactory, AddressFactory addressFactory) {
        this.messageFactory = Objects.requireNonNull(messageFactory, "messageFactory");
        this.headerFactory = Objects.requireNonNull(headerFactory, "headerFactory");
        this.addressFactory = Objects.requireNonNull(addressFactory, "addressFactory");
    }

    /** Local transport details for the Via header. */
    public record Via(String host, int port, String transport) {
    }

    public static String newTag() {
        return randomHex(8);
    }

    public static String newBranch() {
        return BRANCH_MAGIC_COOKIE + randomHex(10);
    }

    private static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    /**
     * An initial INVITE.
     *
     * @param target   Request-URI and To
     * @param from     our identity
     * @param contact  where the remote party reaches us
     * @param callId   SIP Call-ID value
     * @param via      our transport for the Via header
     * @param sdpOffer the SDP offer body
     */
    public Request createInvite(URI target, SipAddress from, SipAddress contact, String callId, Via via,
                                String sdpOffer, String userAgent) {
        Objects.requireNonNull(sdpOffer, "sdpOffer");
        try {
            Request request = createRequest(Request.INVITE, target, toAddress(target, null), from, callId, 1L, via);
            request.addHeader(headerFactory.createContactHeader(toAddress(contact)));
            if (userAgent != null) {
                request.addHeader(headerFactory.createUserAgentHeader(List.of(userAgent)));
            }
            request.addHeader(headerFactory.createAllowHeader("INVITE, ACK, CANCEL, BYE, OPTIONS"));
            ContentTypeHeader contentType = headerFactory.createContentTypeHeader("application", "sdp");
            request.setContent(sdpOffer, contentType);
            return request;
        } catch (ParseException | InvalidArgumentException e) {
            throw new SipStackException("cannot build INVITE to " + target, e);
        }
    }

    /** A REGISTER for {@code aor} at {@code registrar} with the given expiry and CSeq. */
    public Request createRegister(SipURI registrar, SipAddress aor, SipAddress contact, String callId, long cseq,
                                  Via via, int expiresSeconds, String userAgent) {
        try {
            Address aorAddress = toAddress(aor);
            Request request = createRequest(Request.REGISTER, registrar, aorAddress, aor, callId, cseq, via);
            ContactHeader contactHeader = headerFactory.createContactHeader(toAddress(contact));
            request.addHeader(contactHeader);
            request.addHeader(headerFactory.createExpiresHeader(expiresSeconds));
            if (userAgent != null) {
                request.addHeader(headerFactory.createUserAgentHeader(List.of(userAgent)));
            }
            return request;
        } catch (ParseException | InvalidArgumentException e) {
            throw new SipStackException("cannot build REGISTER to " + registrar, e);
        }
    }

    private Request createRequest(String method, URI requestUri, Address to, SipAddress from, String callId, long cseq,
                                  Via via) throws ParseException, InvalidArgumentException {
        FromHeader fromHeader = headerFactory.createFromHeader(toAddress(from), newTag());
        ToHeader toHeader = headerFactory.createToHeader(to, null);
        CallIdHeader callIdHeader = headerFactory.createCallIdHeader(callId);
        CSeqHeader cSeqHeader = headerFactory.createCSeqHeader(cseq, method);
        MaxForwardsHeader maxForwards = headerFactory.createMaxForwardsHeader(70);
        ViaHeader viaHeader = headerFactory.createViaHeader(via.host(), via.port(), via.transport(), newBranch());
        viaHeader.setRPort();
        return messageFactory.createRequest(requestUri, method, callIdHeader, cSeqHeader, fromHeader, toHeader,
                List.of(viaHeader), maxForwards);
    }

    /** Parses a destination into a Request-URI: a full sip/sips/tel URI, or a user part at {@code domain}. */
    public URI targetUri(String destination, String domain) {
        try {
            String d = destination.trim();
            if (d.startsWith("sip:") || d.startsWith("sips:")) {
                return addressFactory.createURI(d);
            }
            String user = d.contains("@") ? d.substring(0, d.indexOf('@')) : d;
            String host = d.contains("@") ? d.substring(d.indexOf('@') + 1) : domain;
            return sipUri(SipAddress.of(user, host));
        } catch (ParseException e) {
            throw new SipStackException("not a valid destination: " + destination, e);
        }
    }

    public SipURI sipUri(SipAddress address) throws ParseException {
        SipURI uri = addressFactory.createSipURI(address.user().isEmpty() ? null : address.user(), address.hostOnly());
        int port = address.portOrMinusOne();
        if (port > 0) {
            try {
                uri.setPort(port);
            } catch (IllegalArgumentException e) {
                throw new ParseException("bad port in " + address.host(), 0);
            }
        }
        return uri;
    }

    private Address toAddress(SipAddress address) throws ParseException {
        Address a = addressFactory.createAddress(sipUri(address));
        if (address.displayName().isPresent()) {
            a.setDisplayName(address.displayName().get());
        }
        return a;
    }

    private Address toAddress(URI uri, String displayName) throws ParseException {
        Address a = addressFactory.createAddress(uri);
        if (displayName != null) {
            a.setDisplayName(displayName);
        }
        return a;
    }
}
