package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashSet;
import java.util.Set;

/** A small builder for the JSON Schema of a tool's input. */
final class Schema {
    private final ObjectNode root = Views.JSON.createObjectNode();
    private final ObjectNode properties;
    private final ArrayNode required;
    private final Set<String> names = new LinkedHashSet<>();

    private Schema() {
        root.put("type", "object");
        properties = root.putObject("properties");
        required = root.putArray("required");
        root.put("additionalProperties", false);
    }

    static Schema object() {
        return new Schema();
    }

    Schema string(String name, String description, boolean isRequired) {
        return prop(name, "string", description, isRequired);
    }

    Schema integer(String name, String description) {
        return prop(name, "integer", description, false);
    }

    Schema number(String name, String description) {
        return prop(name, "number", description, false);
    }

    Schema bool(String name, String description) {
        return prop(name, "boolean", description, false);
    }

    Schema choice(String name, String description, String... values) {
        prop(name, "string", description, false);
        ArrayNode e = ((ObjectNode) properties.get(name)).putArray("enum");
        for (String v : values) {
            e.add(v);
        }
        return this;
    }

    private Schema prop(String name, String type, String description, boolean isRequired) {
        ObjectNode p = properties.putObject(name);
        p.put("type", type);
        p.put("description", description);
        if (isRequired) {
            required.add(name);
        }
        names.add(name);
        return this;
    }

    ObjectNode node() {
        return root;
    }

    Set<String> names() {
        return Set.copyOf(names);
    }
}
