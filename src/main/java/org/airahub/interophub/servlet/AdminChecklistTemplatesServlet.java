package org.airahub.interophub.servlet;

import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.model.EsChecklistTemplate;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.ChecklistFeedback;
import org.airahub.interophub.service.ChecklistService;

/**
 * Messaging &gt; Checklist Templates (docs/admin-reorganization-plan.md, section 4 "Later"): the versioned
 * checklist templates used by initiatives and small groups, next to Communication Bundle Templates. InteropHub
 * admins only. Moved from {@code /es/initiatives/templates}, which now redirects here.
 * <ul>
 * <li>{@code /admin/checklist-templates}: versions, upload (preview, then save as current);</li>
 * <li>{@code /admin/checklist-templates/{id}}: one version's Markdown; {@code /{id}/download} downloads it;</li>
 * <li>{@code /admin/checklist-templates/feedback/{INITIATIVE|SMALL_GROUP}}: how organizers changed it.</li>
 * </ul>
 */
public class AdminChecklistTemplatesServlet extends HttpServlet {

    static final String HREF = "/admin/checklist-templates";
    static final String STYLESHEET = "/css/initiative-checklist.css?v=6";

    private final ChecklistService checklists = new ChecklistService();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        if (AdminAccessGuard.requireAdmin(request, response).isEmpty()) {
            return;
        }
        String[] parts = parts(request.getPathInfo());
        if (parts.length == 2 && "feedback".equals(parts[0])) {
            EsChecklistTemplate.Kind kind = kind(parts[1]);
            if (kind == null) {
                notFound(request, response);
                return;
            }
            ChecklistFeedback.Report report = checklists.feedback(kind);
            render(request, response, ChecklistPageRenderer.kindLabel(kind.name()) + " template feedback",
                    out -> ChecklistPageRenderer.feedback(out, request.getContextPath(), kind, report));
            return;
        }
        if (parts.length == 1 || (parts.length == 2 && "download".equals(parts[1]))) {
            EsChecklistTemplate template = template(parts[0]);
            if (template == null) {
                notFound(request, response);
                return;
            }
            if (parts.length == 2) {
                response.setContentType("text/markdown;charset=UTF-8");
                response.setHeader("Content-Disposition", "attachment; filename=\"" + template.getTemplateKind()
                        .name().toLowerCase(Locale.US) + "-v" + template.getVersionNo() + ".md\"");
                response.getWriter().write(template.getSourceMarkdown());
                return;
            }
            render(request, response, template.getTitle(),
                    out -> ChecklistPageRenderer.templateSource(out, request.getContextPath(), template));
            return;
        }
        if (parts.length != 0) {
            notFound(request, response);
            return;
        }
        String saved = request.getParameter("saved") != null ? "Template saved." : null;
        renderList(request, response, FormInput.none(), null, saved);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        Optional<User> admin = AdminAccessGuard.requireAdmin(request, response);
        if (admin.isEmpty()) {
            return;
        }
        if (parts(request.getPathInfo()).length != 0) {
            notFound(request, response);
            return;
        }
        String action = request.getParameter("action");
        String markdown = request.getParameter("markdown");
        try {
            if ("save-template".equals(action)) {
                checklists.saveUpload(admin.get(), markdown);
                response.sendRedirect(request.getContextPath() + HREF + "?saved=1");
                return;
            }
            ChecklistService.TemplatePreview preview = checklists.previewUpload(markdown);
            if (!preview.ok()) {
                throw new IllegalArgumentException(preview.errorText());
            }
            renderList(request, response, FormInput.replay(request, "preview-template", null, null), preview, null);
        } catch (IllegalArgumentException ex) {
            renderList(request, response, FormInput.replay(request, action, ex.getMessage(), null), null, null);
        }
    }

    /** Where an old {@code /es/initiatives/templates...} path now lives. */
    static String newPath(String oldRest) {
        String rest = oldRest == null ? "" : oldRest;
        while (rest.startsWith("/")) {
            rest = rest.substring(1);
        }
        return rest.isEmpty() ? HREF : HREF + "/" + rest;
    }

    private void renderList(HttpServletRequest request, HttpServletResponse response, FormInput input,
            ChecklistService.TemplatePreview preview, String message) throws IOException {
        render(request, response, "Checklist Templates", out -> {
            if (message != null) {
                out.println("          <div class=\"aira-alert aira-alert--success\"><p>"
                        + InitiativeHtml.esc(message) + "</p></div>");
            }
            ChecklistPageRenderer.templates(out, request.getContextPath(), checklists.templates(), preview, input);
        });
    }

    private void notFound(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        render(request, response, "Checklist Templates", out -> out.println(
                "          <div class=\"aira-empty-state\"><p class=\"aira-empty-state__title\">That checklist"
                        + " template is not available.</p></div>"));
    }

    private static void render(HttpServletRequest request, HttpServletResponse response, String title,
            AdminShellRenderer.ContentRenderer body) throws IOException {
        AdminShellRenderer.render(request, response, title + " - InteropHub", AdminSection.MESSAGING, HREF,
                STYLESHEET, null, body);
    }

    private EsChecklistTemplate template(String idText) {
        try {
            long id = Long.parseLong(idText);
            return id > 0 ? checklists.findTemplate(id).orElse(null) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static EsChecklistTemplate.Kind kind(String name) {
        try {
            return EsChecklistTemplate.Kind.valueOf(name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    static String[] parts(String pathInfo) {
        String path = pathInfo == null ? "" : pathInfo.trim();
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path.isEmpty() ? new String[0] : path.split("/");
    }
}
