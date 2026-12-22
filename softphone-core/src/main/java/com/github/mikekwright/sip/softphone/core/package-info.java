/**
 * Shared softphone API (spec 002). Every front end (the stdio MCP server and the terminal UI)
 * talks to a {@link com.github.mikekwright.sip.softphone.core.Softphone} and nothing else.
 *
 * <p>Rules: no type in this module may reference Netty, JAIN SIP, MCP, JSON or terminal
 * libraries. Operations are asynchronous and return {@link java.util.concurrent.CompletableFuture}s;
 * observation is through ordered {@link com.github.mikekwright.sip.softphone.core.event.CallEvent}s.
 */
package com.github.mikekwright.sip.softphone.core;
