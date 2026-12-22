/**
 * Reproducible SIP testing (spec 014, WD-SIP-35): an in-process, scriptable SIP peer that can act
 * as callee, caller and registrar, with RTP echo or playback; a virtual-time session executor;
 * fake speech backends; and the loopback softphone used by the {@code loopback} profile.
 * Every peer run keeps a message log so a test can assert the exact SIP exchange.
 */
package com.github.mikekwright.sip.softphone.testkit;
