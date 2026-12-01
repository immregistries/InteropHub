package org.airahub.interophub.servlet;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import java.util.logging.Logger;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideApiErrors;
import org.airahub.interophub.service.GuideApiException;
import org.airahub.interophub.service.GuideHelp;
import org.airahub.interophub.service.GuideRequestAuth;
import org.airahub.interophub.service.GuideScopes;
import org.airahub.interophub.service.TopicApiService;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Topic API ({@code docs/tasks/topic-mcp-tools.md}, Section 7), behind {@link GuideBearerTokenFilter}:
 * <ul>
 * <li>{@code GET /api/topic-spaces}</li>
 * <li>{@code GET /api/topic-spaces/{spaceCode}}</li>
 * <li>{@code GET /api/topic-spaces/{spaceCode}/topics?status=&q=&updatedSince=}</li>
 * <li>{@code POST /api/topic-spaces/{spaceCode}/topics?dryRun=}</li>
 * <li>{@code GET /api/topics/{topicCode or topicId}}</li>
 * <li>{@code PATCH /api/topics/{topicCode or topicId}?dryRun=}</li>
 * </ul>
 * Reads need {@code topics:read}; writes need {@code topics:write}.
 */
public class TopicApiServlet extends HttpServlet {
    private static final Logger LOGGER = Logger.getLogger(TopicApiServlet.class.getName());

    private final TopicApiService service;

    public TopicApiServlet() {
        this(null);
    }

    TopicApiServlet(TopicApiService service) {
        this.service = service;
    }

    @Override
    public void init() {
        GuideHelp.useHubSettings();
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        try {
            route(request, response);
        } catch (GuideApiException ex) {
            GuideApiErrors.write(response, ex);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.SEVERE, "Topic API failed", ex);
            GuideApiErrors.serverError(response);
        }
    }

    private void route(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String method = request.getMethod() == null ? "" : request.getMethod().toUpperCase();
        String[] parts = GuideApiServlet.parts(request);
        // parts[0] is "", parts[1] is "api".
        if (parts.length >= 3 && "topic-spaces".equals(parts[2])) {
            if (parts.length == 3) {
                if (!allow(response, method, "GET")) {
                    return;
                }
                if (GuideRequestAuth.requireScope(request, response, GuideScopes.TOPICS_READ)) {
                    write(response, 200, service().listSpaces(user(request)));
                }
                return;
            }
            String spaceCode = segment(parts[3]);
            if (parts.length == 4) {
                if (!allow(response, method, "GET")) {
                    return;
                }
                if (GuideRequestAuth.requireScope(request, response, GuideScopes.TOPICS_READ)) {
                    write(response, 200, service().space(user(request), spaceCode));
                }
                return;
            }
            if (parts.length == 5 && "topics".equals(parts[4])) {
                if ("GET".equals(method)) {
                    if (GuideRequestAuth.requireScope(request, response, GuideScopes.TOPICS_READ)) {
                        write(response, 200, service().listTopics(user(request), spaceCode,
                                request.getParameter("status"), request.getParameter("q"),
                                request.getParameter("updatedSince")));
                    }
                    return;
                }
                if (!allow(response, method, "GET, POST")) {
                    return;
                }
                if (GuideRequestAuth.requireScope(request, response, GuideScopes.TOPICS_WRITE)) {
                    boolean dryRun = dryRun(request);
                    JSONObject result = service().create(user(request), tokenId(request), spaceCode,
                            jsonBody(request), dryRun);
                    write(response, dryRun ? 200 : 201, result);
                }
                return;
            }
        }
        if (parts.length == 4 && "topics".equals(parts[2])) {
            String topicRef = segment(parts[3]);
            if ("GET".equals(method)) {
                if (GuideRequestAuth.requireScope(request, response, GuideScopes.TOPICS_READ)) {
                    write(response, 200, service().topic(user(request), topicRef));
                }
                return;
            }
            if (!allow(response, method, "GET, PATCH")) {
                return;
            }
            if (GuideRequestAuth.requireScope(request, response, GuideScopes.TOPICS_WRITE)) {
                write(response, 200, service().update(user(request), tokenId(request), topicRef,
                        jsonBody(request), dryRun(request)));
            }
            return;
        }
        GuideApiErrors.write(response, GuideApiException.notFound("No topic API at that path."));
    }

    /** True when {@code method} is one of {@code allowed}; otherwise writes 405. */
    private static boolean allow(HttpServletResponse response, String method, String allowed) throws IOException {
        for (String candidate : allowed.split(",\\s*")) {
            if (candidate.equals(method)) {
                return true;
            }
        }
        response.setHeader("Allow", allowed);
        GuideApiErrors.invalidRequest(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                "Method " + method + " is not supported here. Use " + allowed + ".");
        return false;
    }

    private static String segment(String raw) {
        try {
            return URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw GuideApiException.notFound("No topic API at that path.");
        }
    }

    static JSONObject jsonBody(HttpServletRequest request) throws IOException {
        byte[] bytes = request.getInputStream().readNBytes(200_001);
        if (bytes.length > 200_000) {
            throw GuideApiException.invalidRequest("The request body is too large.");
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.isBlank()) {
            throw GuideApiException.invalidRequest("A JSON body is required.");
        }
        try {
            return new JSONObject(text);
        } catch (JSONException ex) {
            throw GuideApiException.invalidRequest("The request body is not a valid JSON object.");
        }
    }

    static boolean dryRun(HttpServletRequest request) {
        String value = request.getParameter("dryRun");
        if (value == null || value.isBlank() || "false".equals(value)) {
            return false;
        }
        if ("true".equals(value)) {
            return true;
        }
        throw GuideApiException.invalidRequest("dryRun must be true or false.");
    }

    private static User user(HttpServletRequest request) {
        return (User) request.getAttribute(GuideRequestAuth.USER);
    }

    private static Long tokenId(HttpServletRequest request) {
        Object value = request.getAttribute(GuideRequestAuth.TOKEN_ID);
        return value instanceof Long id ? id : null;
    }

    private static void write(HttpServletResponse response, int status, JSONObject json) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(json.toString());
    }

    private TopicApiService service() {
        return service != null ? service : new TopicApiService();
    }
}
