package com.github.mikekwright.sip.softphone.core.call;

import java.util.Objects;

/** Identity of one text injection within a call, such as {@code text-3}. */
public record InjectionId(String value) {
    public InjectionId {
        Objects.requireNonNull(value, "value");
    }

    @Override
    public String toString() {
        return value;
    }
}
