package com.github.mikekwright.sip.softphone.testkit;

import com.github.mikekwright.sip.softphone.core.Softphone;
import com.github.mikekwright.sip.softphone.runtime.RuntimeDiagnostics;
import com.github.mikekwright.sip.softphone.runtime.SoftphoneRuntime;
import com.github.mikekwright.sip.softphone.runtime.config.Profile;
import com.github.mikekwright.sip.softphone.runtime.config.SoftphoneConfig;

import java.util.Optional;

/**
 * How the front ends (MCP server and TUI) start a softphone from configuration: the
 * {@code loopback} profile gets a {@link LoopbackSoftphone}, every other profile a real
 * {@link SoftphoneRuntime}. Keeps the front ends free of runtime wiring (spec 013).
 */
public final class Softphones {
    private Softphones() {
    }

    public static Softphone open(SoftphoneConfig config) {
        return config.profile() == Profile.LOOPBACK ? LoopbackSoftphone.start(config) : SoftphoneRuntime.start(config);
    }

    /** The configuration the softphone was started with, when it is one this module started. */
    public static Optional<SoftphoneConfig> config(Softphone phone) {
        return switch (phone) {
            case SoftphoneRuntime r -> Optional.of(r.config());
            case LoopbackSoftphone l -> Optional.of(l.runtime().config());
            default -> Optional.empty();
        };
    }

    /** The diagnostics snapshot (spec 015), when the softphone is one this module started. */
    public static Optional<RuntimeDiagnostics> diagnostics(Softphone phone) {
        return switch (phone) {
            case SoftphoneRuntime r -> Optional.of(r.diagnostics());
            case LoopbackSoftphone l -> Optional.of(l.runtime().diagnostics());
            default -> Optional.empty();
        };
    }
}
