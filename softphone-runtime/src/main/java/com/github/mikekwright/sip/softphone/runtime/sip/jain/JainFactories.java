package com.github.mikekwright.sip.softphone.runtime.sip.jain;

import javax.sip.InvalidArgumentException;
import javax.sip.ListeningPoint;
import javax.sip.ObjectInUseException;
import javax.sip.PeerUnavailableException;
import javax.sip.SipFactory;
import javax.sip.SipProvider;
import javax.sip.SipStack;
import javax.sip.TransportNotSupportedException;
import javax.sip.address.AddressFactory;
import javax.sip.header.HeaderFactory;
import javax.sip.message.MessageFactory;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Properties;

/**
 * Creates the JAIN SIP stack, factories and provider. Ported back to Java from the legacy
 * Kotlin {@code JainFactories}; failures are unchecked {@link SipStackException}s.
 */
public final class JainFactories {
    private final SipFactory sipFactory;

    public JainFactories() {
        sipFactory = SipFactory.getInstance();
        sipFactory.setPathName("gov.nist");
    }

    public HeaderFactory headerFactory() {
        try {
            return sipFactory.createHeaderFactory();
        } catch (PeerUnavailableException e) {
            throw new SipStackException("cannot create header factory", e);
        }
    }

    public MessageFactory messageFactory() {
        try {
            return sipFactory.createMessageFactory();
        } catch (PeerUnavailableException e) {
            throw new SipStackException("cannot create message factory", e);
        }
    }

    public AddressFactory addressFactory() {
        try {
            return sipFactory.createAddressFactory();
        } catch (PeerUnavailableException e) {
            throw new SipStackException("cannot create address factory", e);
        }
    }

    /**
     * Creates a stack. {@code properties} must hold a unique {@code javax.sip.STACK_NAME}; logging
     * is routed to SLF4J unless the caller set its own loggers.
     */
    public SipStack createSipStack(Properties properties) {
        Properties p = new Properties();
        p.putAll(properties);
        p.putIfAbsent("gov.nist.javax.sip.STACK_LOGGER", Slf4jStackLogger.class.getName());
        p.putIfAbsent("gov.nist.javax.sip.SERVER_LOGGER", Slf4jServerLogger.class.getName());
        // The RI only calls the server logger when its trace level is at least DEBUG; the logger
        // itself then decides from diagnostics.sip-trace whether to write anything.
        p.putIfAbsent("gov.nist.javax.sip.TRACE_LEVEL", "DEBUG");
        // The RI builds its TLS context at start-up even without a TLS listening point, and fails
        // when javax.net.ssl.trustStore is set without a password. TLS is not supported yet
        // (WD-SIP-37); give it the JDK's well-known default store password so start-up works.
        if (System.getProperty("javax.net.ssl.trustStore") != null
                && System.getProperty("javax.net.ssl.trustStorePassword") == null) {
            p.putIfAbsent("javax.net.ssl.trustStorePassword", "changeit");
        }
        try {
            return sipFactory.createSipStack(p);
        } catch (PeerUnavailableException e) {
            throw new SipStackException("cannot create SIP stack", e);
        }
    }

    /** Creates a listening point; port 0 picks a free port, which the RI cannot do itself. */
    public ListeningPoint createListeningPoint(SipStack stack, String address, int port, String transport) {
        try {
            return stack.createListeningPoint(address, port == 0 ? freePort(address, transport) : port, transport);
        } catch (TransportNotSupportedException | InvalidArgumentException e) {
            throw new SipStackException("cannot listen on " + address + ":" + port + "/" + transport, e);
        }
    }

    /** A port that was free a moment ago on {@code address}. */
    public static int freePort(String address, String transport) {
        try {
            InetAddress a = InetAddress.getByName(address);
            if ("udp".equalsIgnoreCase(transport)) {
                try (DatagramSocket s = new DatagramSocket(0, a)) {
                    return s.getLocalPort();
                }
            }
            try (ServerSocket s = new ServerSocket(0, 1, a)) {
                return s.getLocalPort();
            }
        } catch (IOException e) {
            throw new SipStackException("no free port on " + address, e);
        }
    }

    public SipProvider createSipProvider(SipStack stack, ListeningPoint listeningPoint) {
        try {
            return stack.createSipProvider(listeningPoint);
        } catch (ObjectInUseException e) {
            throw new SipStackException("listening point already in use", e);
        }
    }
}
