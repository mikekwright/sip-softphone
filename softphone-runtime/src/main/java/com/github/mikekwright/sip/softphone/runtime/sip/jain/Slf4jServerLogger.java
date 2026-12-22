package com.github.mikekwright.sip.softphone.runtime.sip.jain;

import gov.nist.core.ServerLogger;
import gov.nist.javax.sip.message.SIPMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sip.SipStack;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Opt-in SIP message trace (spec 015). Enabled by the stack property {@value #TRACE_PROPERTY},
 * which the adapter sets from {@code diagnostics.sip-trace}. Writes to logger {@code sip.trace}
 * at INFO, with Authorization and Proxy-Authorization values redacted.
 */
public final class Slf4jServerLogger implements ServerLogger {
    public static final String TRACE_PROPERTY = "softphone.sip-trace";
    private static final Logger log = LoggerFactory.getLogger("sip.trace");
    private static final Pattern AUTH = Pattern.compile("(?im)^((?:Proxy-)?Authorization\\s*:).*$");
    private volatile boolean enabled;

    /** Removes credentials from a SIP message before it is logged. */
    public static String redact(String message) {
        return AUTH.matcher(message).replaceAll("$1 <redacted>");
    }

    @Override
    public void closeLogFile() {
    }

    @Override
    public void logMessage(SIPMessage message, String from, String to, boolean sender, long time) {
        write(message, from, to, sender);
    }

    @Override
    public void logMessage(SIPMessage message, String from, String to, String status, boolean sender, long time) {
        write(message, from, to, sender);
    }

    @Override
    public void logMessage(SIPMessage message, String from, String to, String status, boolean sender) {
        write(message, from, to, sender);
    }

    private void write(SIPMessage message, String from, String to, boolean sender) {
        if (enabled && log.isInfoEnabled()) {
            log.info("{} {} -> {}\n{}", sender ? "SEND" : "RECV", from, to, redact(message.encode()));
        }
    }

    @Override
    public void logException(Exception ex) {
        log.debug("SIP stack exception", ex);
    }

    @Override
    public void setStackProperties(Properties stackProperties) {
        enabled = Boolean.parseBoolean(stackProperties.getProperty(TRACE_PROPERTY, "false"));
    }

    @Override
    public void setSipStack(SipStack sipStack) {
    }
}
