package com.github.mikekwright.sip.softphone.mcp;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Set;

/**
 * One MCP tool: its listing and its handler.
 *
 * @param readOnly    hint for clients: the tool changes nothing
 * @param destructive hint for clients: the tool can end a call
 */
record Tool(String name, String title, String description, ObjectNode inputSchema, Set<String> argumentNames,
            boolean readOnly,
            boolean destructive, Handler handler) {

    static Tool of(String name, String title, String description, Schema schema, boolean readOnly,
                   boolean destructive, Handler handler) {
        return new Tool(name, title, description, schema.node(), schema.names(), readOnly, destructive, handler);
    }

    @FunctionalInterface
    interface Handler {
        ObjectNode call(Args args, ToolContext context) throws Exception;
    }

    ObjectNode listing() {
        ObjectNode n = Views.JSON.createObjectNode();
        n.put("name", name);
        n.put("title", title);
        n.put("description", description);
        n.set("inputSchema", inputSchema);
        ObjectNode a = n.putObject("annotations");
        a.put("title", title);
        a.put("readOnlyHint", readOnly);
        a.put("destructiveHint", destructive);
        a.put("openWorldHint", true);
        return n;
    }
}
