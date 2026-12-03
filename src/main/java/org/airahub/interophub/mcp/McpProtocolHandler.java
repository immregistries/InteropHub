package org.airahub.interophub.mcp;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideApiException;
import org.airahub.interophub.service.GuideScopes;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Streamable HTTP MCP, hand-written (decision of the H0 experiment, 2026-10-30): one JSON-RPC message
 * per POST, a JSON response (no SSE), a server-minted session, and {@code MCP-Protocol-Version}
 * checked on later requests. Authentication happens before this class, in
 * {@code GuideBearerTokenFilter}; each tool's scope is checked here.
 *
 * <p>A tool failure that the caller can act on (a {@link GuideApiException}, or a missing scope) is a
 * tool result with {@code isError: true} whose text is the same JSON error body the HTTP API returns.
 */
public final class McpProtocolHandler {

    public static final List<String> SUPPORTED_PROTOCOL_VERSIONS = List.of(
            "2025-03-26", "2025-06-18", "2025-11-25");

    public static final String LATEST_PROTOCOL_VERSION = "2025-11-25";

    public static final String SESSION_HEADER = "Mcp-Session-Id";

    public static final String PROTOCOL_VERSION_HEADER = "MCP-Protocol-Version";

    private static final Logger LOGGER = Logger.getLogger(McpProtocolHandler.class.getName());

    private static final String JSON = "application/json;charset=UTF-8";

    private static final Duration SESSION_TTL = Duration.ofHours(12);

    private static final int MAX_SESSIONS = 5_000;

    private static final int PARSE_ERROR = -32700;

    private static final int INVALID_REQUEST = -32600;

    private static final int METHOD_NOT_FOUND = -32601;

    private static final int INVALID_PARAMS = -32602;

    private static final int INTERNAL_ERROR = -32603;

    private final Map<String, McpTool> tools = new LinkedHashMap<>();

    private final String serverVersion;

    private final String instructions;

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    public McpProtocolHandler(List<McpTool> tools, String serverVersion, String instructions) {
        for (McpTool tool : tools) {
            this.tools.put(tool.name(), tool);
        }
        this.serverVersion = serverVersion;
        this.instructions = instructions;
    }

    public McpHttpResult handle(Caller caller, String httpMethod, String sessionId, String protocolVersionHeader,
            String body) {
        if (caller == null || caller.user() == null || caller.user().getUserId() == null) {
            throw new IllegalArgumentException("MCP requests are authenticated before they reach the protocol handler.");
        }
        String method = httpMethod == null ? "" : httpMethod.toUpperCase();
        if ("DELETE".equals(method)) {
            return deleteSession(caller, sessionId);
        }
        if (!"POST".equals(method)) {
            return new McpHttpResult(405, null, Map.of("Allow", "POST, DELETE"), "");
        }
        return post(caller, sessionId, protocolVersionHeader, body);
    }

    private McpHttpResult deleteSession(Caller caller, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return error(400, null, INVALID_REQUEST, "Mcp-Session-Id header is required.");
        }
        Session session = liveSession(sessionId, caller.user().getUserId());
        if (session == null) {
            return error(404, null, INVALID_REQUEST, "Session not found.");
        }
        sessions.remove(sessionId, session);
        return new McpHttpResult(204, null, Map.of(), "");
    }

    private McpHttpResult post(Caller caller, String sessionId, String protocolVersionHeader, String body) {
        if (body == null) {
            return error(413, null, INVALID_REQUEST, "Request body is too large.");
        }
        String trimmed = body.trim();
        if (trimmed.isEmpty()) {
            return error(400, null, PARSE_ERROR, "Empty body.");
        }
        if (trimmed.startsWith("[")) {
            return error(400, null, INVALID_REQUEST, "JSON-RPC batches are not supported.");
        }
        JSONObject message;
        try {
            message = new JSONObject(trimmed);
        } catch (JSONException ex) {
            return error(400, null, PARSE_ERROR, "Body is not a JSON object.");
        }
        Object id = idOf(message);
        if (!"2.0".equals(message.optString("jsonrpc", ""))) {
            return error(400, id, INVALID_REQUEST, "jsonrpc must be \"2.0\".");
        }
        String rpcMethod = message.optString("method", "");
        if (rpcMethod.isEmpty()) {
            if (id == null) {
                return accepted(null);
            }
            return error(400, id, INVALID_REQUEST, "method is required.");
        }
        if ("initialize".equals(rpcMethod)) {
            if (id == null) {
                return error(400, null, INVALID_REQUEST, "initialize requires an id.");
            }
            return initialize(caller, id, message.optJSONObject("params"));
        }
        SessionLookup lookup = requireSession(caller, sessionId, protocolVersionHeader, id);
        if (lookup.error() != null) {
            return lookup.error();
        }
        String openSessionId = lookup.session().id();
        if (id == null) {
            return accepted(openSessionId);
        }
        try {
            return switch (rpcMethod) {
                case "ping" -> result(id, new JSONObject(), openSessionId);
                case "tools/list" -> result(id, toolsList(), openSessionId);
                case "tools/call" -> toolsCall(caller, id, message.optJSONObject("params"), openSessionId);
                default -> error(200, id, METHOD_NOT_FOUND, "Method not found: " + rpcMethod, openSessionId);
            };
        } catch (RuntimeException ex) {
            LOGGER.log(Level.SEVERE, "MCP method failed: " + rpcMethod, ex);
            return error(500, id, INTERNAL_ERROR, "Request failed.", openSessionId);
        }
    }

    private McpHttpResult initialize(Caller caller, Object id, JSONObject params) {
        String requested = params == null ? "" : params.optString("protocolVersion", "");
        String negotiated = SUPPORTED_PROTOCOL_VERSIONS.contains(requested) ? requested : LATEST_PROTOCOL_VERSION;
        pruneSessions();
        String sessionId = UUID.randomUUID().toString();
        sessions.put(sessionId, new Session(sessionId, negotiated, caller.user().getUserId(), Instant.now()));
        JSONObject result = new JSONObject();
        result.put("protocolVersion", negotiated);
        result.put("capabilities", new JSONObject().put("tools", new JSONObject().put("listChanged", false)));
        result.put("serverInfo", new JSONObject().put("name", "interophub").put("version", serverVersion));
        if (instructions != null && !instructions.isBlank()) {
            result.put("instructions", instructions);
        }
        return result(id, result, sessionId);
    }

    private JSONObject toolsList() {
        JSONArray list = new JSONArray();
        for (McpTool tool : tools.values()) {
            JSONObject json = new JSONObject();
            json.put("name", tool.name());
            json.put("description", tool.description());
            json.put("inputSchema", tool.inputSchema());
            json.put("annotations", new JSONObject().put("readOnlyHint", tool.readOnly()));
            list.put(json);
        }
        return new JSONObject().put("tools", list);
    }

    private McpHttpResult toolsCall(Caller caller, Object id, JSONObject params, String sessionId) {
        if (params == null) {
            return error(200, id, INVALID_PARAMS, "tools/call requires params.", sessionId);
        }
        String name = params.optString("name", "");
        McpTool tool = tools.get(name);
        if (tool == null) {
            return error(200, id, INVALID_PARAMS, "Unknown tool: " + name, sessionId);
        }
        JSONObject arguments = new JSONObject();
        if (params.has("arguments") && !params.isNull("arguments")) {
            Object raw = params.get("arguments");
            if (!(raw instanceof JSONObject object)) {
                return error(200, id, INVALID_PARAMS, "arguments must be an object.", sessionId);
            }
            arguments = object;
        }
        if (!GuideScopes.satisfied(caller.scopes(), tool.requiredScope())) {
            String scope = tool.requiredScope().split(java.util.regex.Pattern.quote("|"))[0];
            String scopes = tool.requiredScope().replace("|", " or ");
            JSONObject body = new JSONObject();
            body.put("error", "insufficient_scope");
            body.put("requiredScope", scope);
            body.put("message", "The access token does not include the " + scopes
                    + " scope, which " + tool.name() + " needs. Create a personal access token with "
                    + scopes + " on your InteropHub account page.");
            return result(id, toolResult(body, true), sessionId);
        }
        try {
            JSONObject output = tool.call(caller, arguments);
            return result(id, toolResult(output, false), sessionId);
        } catch (GuideApiException ex) {
            return result(id, toolResult(errorBody(ex), true), sessionId);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.SEVERE, "MCP tool failed: " + name, ex);
            JSONObject body = new JSONObject().put("error", "server_error").put("message", "Something went wrong.");
            return result(id, toolResult(body, true), sessionId);
        }
    }

    static JSONObject errorBody(GuideApiException ex) {
        JSONObject body = new JSONObject();
        body.put("error", ex.getError());
        body.put("status", ex.getStatus());
        if (ex.getField() != null) {
            body.put("field", ex.getField());
        }
        body.put("message", ex.getMessage());
        if (ex.getCurrentJson() != null) {
            body.put("current", new JSONObject(ex.getCurrentJson()));
        }
        return body;
    }

    private static JSONObject toolResult(JSONObject output, boolean isError) {
        JSONObject result = new JSONObject();
        result.put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", output.toString(2))));
        if (!isError) {
            result.put("structuredContent", output);
        }
        result.put("isError", isError);
        return result;
    }

    private SessionLookup requireSession(Caller caller, String sessionId, String protocolVersionHeader, Object id) {
        if (sessionId == null || sessionId.isBlank()) {
            return SessionLookup.error(error(400, id, INVALID_REQUEST, "Mcp-Session-Id header is required."));
        }
        Session session = liveSession(sessionId, caller.user().getUserId());
        if (session == null) {
            return SessionLookup.error(error(404, id, INVALID_REQUEST, "Session not found."));
        }
        if (protocolVersionHeader != null && !protocolVersionHeader.isBlank()
                && !SUPPORTED_PROTOCOL_VERSIONS.contains(protocolVersionHeader.trim())) {
            return SessionLookup.error(error(400, id, INVALID_REQUEST,
                    "Unsupported MCP-Protocol-Version. Supported: " + String.join(", ", SUPPORTED_PROTOCOL_VERSIONS)));
        }
        return SessionLookup.ok(session);
    }

    private Session liveSession(String sessionId, Long userId) {
        Session session = sessions.get(sessionId);
        if (session == null) {
            return null;
        }
        if (session.expiresAt().isBefore(Instant.now()) || !session.userId().equals(userId)) {
            if (session.expiresAt().isBefore(Instant.now())) {
                sessions.remove(sessionId, session);
            }
            return null;
        }
        return session;
    }

    private void pruneSessions() {
        Instant now = Instant.now();
        sessions.values().removeIf(session -> session.expiresAt().isBefore(now));
        if (sessions.size() >= MAX_SESSIONS) {
            sessions.values().stream()
                    .sorted((a, b) -> a.createdAt().compareTo(b.createdAt()))
                    .limit(sessions.size() - MAX_SESSIONS + 1L)
                    .toList()
                    .forEach(session -> sessions.remove(session.id(), session));
        }
    }

    int sessionCount() {
        return sessions.size();
    }

    private static Object idOf(JSONObject message) {
        if (!message.has("id") || message.isNull("id")) {
            return null;
        }
        return message.get("id");
    }

    private static McpHttpResult result(Object id, JSONObject result, String sessionId) {
        JSONObject body = new JSONObject();
        body.put("jsonrpc", "2.0");
        body.put("id", id);
        body.put("result", result);
        return new McpHttpResult(200, JSON, sessionHeaders(sessionId), body.toString());
    }

    private static McpHttpResult accepted(String sessionId) {
        return new McpHttpResult(202, null, sessionHeaders(sessionId), "");
    }

    private static McpHttpResult error(int status, Object id, int code, String message) {
        return error(status, id, code, message, null);
    }

    private static McpHttpResult error(int status, Object id, int code, String message, String sessionId) {
        JSONObject error = new JSONObject();
        error.put("code", code);
        error.put("message", message);
        JSONObject body = new JSONObject();
        body.put("jsonrpc", "2.0");
        body.put("id", id == null ? JSONObject.NULL : id);
        body.put("error", error);
        return new McpHttpResult(status, JSON, sessionHeaders(sessionId), body.toString());
    }

    private static Map<String, String> sessionHeaders(String sessionId) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (sessionId != null && !sessionId.isBlank()) {
            headers.put(SESSION_HEADER, sessionId);
        }
        return headers;
    }

    /** Who is calling: the token's user, the token row (null for none), and its scopes. */
    public record Caller(User user, Long tokenId, Set<String> scopes) {
    }

    /** One tool. Throw {@link GuideApiException} for errors the agent should see and act on. */
    public interface McpTool {
        String name();

        String description();

        JSONObject inputSchema();

        String requiredScope();

        boolean readOnly();

        JSONObject call(Caller caller, JSONObject arguments);
    }

    public record McpHttpResult(int status, String contentType, Map<String, String> headers, String body) {
    }

    private record Session(String id, String protocolVersion, Long userId, Instant createdAt) {
        private Instant expiresAt() {
            return createdAt.plus(SESSION_TTL);
        }
    }

    private record SessionLookup(Session session, McpHttpResult error) {
        private static SessionLookup ok(Session session) {
            return new SessionLookup(session, null);
        }

        private static SessionLookup error(McpHttpResult error) {
            return new SessionLookup(null, error);
        }
    }
}
