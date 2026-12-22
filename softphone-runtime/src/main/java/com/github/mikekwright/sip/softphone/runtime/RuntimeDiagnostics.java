package com.github.mikekwright.sip.softphone.runtime;

import com.github.mikekwright.sip.softphone.core.RegistrationStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * A point-in-time view of the whole softphone (spec 015), for the MCP {@code get_diagnostics}
 * tool, the TUI {@code status} command and bug reports. Contains no secrets.
 *
 * @param recentlyEnded the most recent ended calls still kept for lookups, newest last
 */
public record RuntimeDiagnostics(String profile, String account, String sipAddress, int sipPort,
                                 RegistrationStatus registration, Instant startedAt, Duration uptime,
                                 List<CallDiagnostics> activeCalls, List<CallDiagnostics> recentlyEnded) {
    public RuntimeDiagnostics {
        activeCalls = List.copyOf(activeCalls);
        recentlyEnded = List.copyOf(recentlyEnded);
    }
}
