package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;

import java.time.Duration;
import java.util.Iterator;
import java.util.Optional;
import java.util.Set;

/** Typed access to a tool's arguments, with errors a model can act on. */
final class Args {
    private final JsonNode node;

    Args(JsonNode node) {
        this.node = node == null || node.isNull() ? NullNode.getInstance() : node;
        if (!this.node.isNull() && !this.node.isObject()) {
            throw new ToolException("arguments must be an object");
        }
    }

    /** Rejects keys the tool does not define, so typos do not silently fall back to defaults. */
    void allowOnly(Set<String> names) {
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
            String name = it.next();
            if (!names.contains(name)) {
                throw new ToolException("unknown argument '" + name + "'; expected one of " + names);
            }
        }
    }

    String string(String name) {
        return optString(name).orElseThrow(() -> new ToolException("missing required argument '" + name + "'"));
    }

    Optional<String> optString(String name) {
        JsonNode v = node.get(name);
        if (v == null || v.isNull()) {
            return Optional.empty();
        }
        if (!v.isTextual()) {
            throw new ToolException("argument '" + name + "' must be a string");
        }
        String s = v.asText().strip();
        if (s.isEmpty()) {
            throw new ToolException("argument '" + name + "' must not be empty");
        }
        return Optional.of(s);
    }

    Optional<Long> optLong(String name, long min) {
        JsonNode v = node.get(name);
        if (v == null || v.isNull()) {
            return Optional.empty();
        }
        if (!v.isIntegralNumber()) {
            throw new ToolException("argument '" + name + "' must be an integer");
        }
        if (v.asLong() < min) {
            throw new ToolException("argument '" + name + "' must be at least " + min);
        }
        return Optional.of(v.asLong());
    }

    boolean bool(String name, boolean fallback) {
        JsonNode v = node.get(name);
        if (v == null || v.isNull()) {
            return fallback;
        }
        if (!v.isBoolean()) {
            throw new ToolException("argument '" + name + "' must be true or false");
        }
        return v.asBoolean();
    }

    /** A positive number of seconds, at most {@code max}. */
    Optional<Duration> optSeconds(String name, Duration max) {
        JsonNode v = node.get(name);
        if (v == null || v.isNull()) {
            return Optional.empty();
        }
        if (!v.isNumber() || v.asDouble() <= 0) {
            throw new ToolException("argument '" + name + "' must be a positive number of seconds");
        }
        Duration d = Duration.ofMillis(Math.round(v.asDouble() * 1000));
        if (d.compareTo(max) > 0) {
            throw new ToolException("argument '" + name + "' must be at most " + max.toSeconds() + " seconds");
        }
        return Optional.of(d);
    }
}
