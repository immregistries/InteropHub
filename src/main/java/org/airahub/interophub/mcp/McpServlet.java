package org.airahub.interophub.mcp;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideApiErrors;
import org.airahub.interophub.service.GuideHelp;
import org.airahub.interophub.service.GuideRequestAuth;
import org.airahub.interophub.service.GuideReviewService;
import org.airahub.interophub.service.TopicApiService;

/**
 * Remote MCP server at {@code /mcp} (streamable HTTP, JSON responses). {@code GuideBearerTokenFilter}
 * authenticates the personal access token first; this servlet hands the request to
 * {@link McpProtocolHandler}. Today it serves the topic tools; the comment and guide tools (H4) are
 * added to the same list.
 */
public class McpServlet extends HttpServlet {

    private static final Logger LOGGER = Logger.getLogger(McpServlet.class.getName());

    private static final int MAX_BODY_CHARS = 1_000_000;

    static final String INSTRUCTIONS = "InteropHub hosts Topic Spaces, the topics in them, and Topic Reference"
            + " guides. Use these tools to find, read, create, and update topics. Before creating or editing a"
            + " topic, read its space with get_topic_space and use only the names it returns. Search with"
            + " list_topics before creating, so you do not create a duplicate. Run writes with dry_run first,"
            + " show the user the result, and save only after they agree. For a Topic Reference guide's review"
            + " rounds, list_review_rounds shows each reviewer's status, and the review question tools ask"
            + " reviewers questions and summarize their answers. Help for agents: ";

    private McpProtocolHandler protocol;

    @Override
    public void init() {
        GuideHelp.useHubSettings();
        List<McpProtocolHandler.McpTool> tools = new ArrayList<>(TopicTools.all(new TopicApiService()));
        tools.addAll(ReviewTools.all(new GuideReviewService()));
        protocol = new McpProtocolHandler(tools, serverVersion(),
                INSTRUCTIONS + GuideHelp.url(GuideHelp.IF_YOU_ARE_AN_AGENT));
    }

    private String serverVersion() {
        Package pkg = McpServlet.class.getPackage();
        String version = pkg == null ? null : pkg.getImplementationVersion();
        return version == null ? "dev" : version;
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        User user = GuideRequestAuth.requireUser(request, response);
        if (user == null) {
            return;
        }
        Object tokenId = request.getAttribute(GuideRequestAuth.TOKEN_ID);
        McpProtocolHandler.Caller caller = new McpProtocolHandler.Caller(user,
                tokenId instanceof Long id ? id : null, GuideRequestAuth.scopes(request));
        String body = null;
        if ("POST".equalsIgnoreCase(request.getMethod())) {
            body = readBody(request);
        }
        McpProtocolHandler.McpHttpResult result;
        try {
            result = protocol.handle(caller, request.getMethod(),
                    request.getHeader(McpProtocolHandler.SESSION_HEADER),
                    request.getHeader(McpProtocolHandler.PROTOCOL_VERSION_HEADER),
                    body);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.SEVERE, "MCP request failed", ex);
            GuideApiErrors.serverError(response);
            return;
        }
        response.setStatus(result.status());
        for (var header : result.headers().entrySet()) {
            response.setHeader(header.getKey(), header.getValue());
        }
        if (result.body() != null && !result.body().isEmpty()) {
            response.setCharacterEncoding("UTF-8");
            if (result.contentType() != null) {
                response.setContentType(result.contentType());
            }
            response.getWriter().write(result.body());
        }
    }

    /** @return the body, or null when it exceeds the limit */
    private static String readBody(HttpServletRequest request) throws IOException {
        long declared = request.getContentLengthLong();
        if (declared > MAX_BODY_CHARS) {
            return null;
        }
        request.setCharacterEncoding("UTF-8");
        StringBuilder body = new StringBuilder();
        char[] buffer = new char[4096];
        int total = 0;
        try (var reader = request.getReader()) {
            int read;
            while ((read = reader.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BODY_CHARS) {
                    return null;
                }
                body.append(buffer, 0, read);
            }
        }
        return body.toString();
    }
}
