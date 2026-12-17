package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.required;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.dao.DandelionSyncQueueDao;
import org.airahub.interophub.model.DandelionSyncConfig;
import org.airahub.interophub.model.DandelionSyncQueueItem;
import org.airahub.interophub.service.DandelionSyncService;

/**
 * Dandelion Sync for one Topic Space ({@code /admin/spaces/{code}/dandelion-sync}): the space's API settings,
 * its outbound queue and recent failures. The cross-space status list stays at {@code /admin/es/dandelion-sync}.
 */
final class AdminSpaceDandelionSyncPage implements AdminSpacePage.Handler {

    private final DandelionSyncService syncService = new DandelionSyncService();
    private final DandelionSyncQueueDao queueDao = new DandelionSyncQueueDao();

    @Override
    public void get(AdminSpacePage page) throws IOException {
        render(page, loadConfig(page.spaceId()), null, null, null);
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        Long spaceId = page.spaceId();
        String action = page.param("action");
        DandelionSyncConfig config = loadConfig(spaceId);
        String message = null;
        String errorMessage = null;
        DandelionSyncService.ProcessResult processResult = null;
        try {
            if ("save-config".equals(action)) {
                config.setEsTopicSpaceId(spaceId);
                config.setActive(Boolean.TRUE);
                config.setSyncEnabled(page.request.getParameter("syncEnabled") != null);
                config.setApiEndpoint(required(page.param("apiEndpoint"), "API endpoint"));
                config.setApiKey(required(page.param("apiKey"), "API key"));
                config = syncService.saveConfig(config);
                message = "Dandelion sync settings saved.";
            } else if ("full-sync".equals(action)) {
                message = "Queued full sync items: " + syncService.enqueueFullSync(spaceId) + ".";
            } else if ("process-now".equals(action)) {
                processResult = syncService.processPendingQueue(spaceId);
                message = summarizeProcess(processResult);
            } else if ("requeue-projects".equals(action)) {
                message = "Requeued all project items for replay: " + syncService.requeueAllProjects(spaceId) + ".";
            } else if ("requeue-failures".equals(action)) {
                DandelionSyncService.RequeueResult result = syncService.requeueFailuresInDependencyOrder(spaceId);
                message = "Requeued failed items: " + result.getTotalRequeued()
                        + " (projects=" + result.getTopicsRequeued()
                        + ", contacts=" + result.getContactsRequeued()
                        + ", assignments=" + result.getAssignmentsRequeued() + ").";
            }
        } catch (Exception ex) {
            errorMessage = ex.getMessage() == null || ex.getMessage().isBlank()
                    ? "Dandelion sync action failed."
                    : ex.getMessage();
        }
        render(page, config, message, errorMessage, processResult);
    }

    private DandelionSyncConfig loadConfig(Long spaceId) {
        return syncService.findActiveConfigForSpace(spaceId).orElseGet(() -> {
            DandelionSyncConfig config = new DandelionSyncConfig();
            config.setEsTopicSpaceId(spaceId);
            config.setActive(Boolean.TRUE);
            config.setSyncEnabled(Boolean.FALSE);
            config.setApiEndpoint("http://localhost:8080/api/v1/sync");
            config.setApiKey("");
            return config;
        });
    }

    private String summarizeProcess(DandelionSyncService.ProcessResult result) {
        if (result == null) {
            return null;
        }
        if (result.getMessage() != null) {
            return result.getMessage();
        }
        return "Processed " + result.getTotalFetched() + " item(s): " + result.getSentCount() + " sent, "
                + result.getFailedCount() + " failed.";
    }

    private void render(AdminSpacePage page, DandelionSyncConfig config, String message, String errorMessage,
            DandelionSyncService.ProcessResult processResult) throws IOException {
        Long spaceId = page.spaceId();
        Map<DandelionSyncQueueItem.QueueStatus, Long> counts = queueDao.countByStatus(spaceId);
        List<DandelionSyncQueueItem> failures = queueDao.findRecentFailures(spaceId, 20);
        String action = page.href(AdminSpacesServlet.Tab.DANDELION_SYNC);

        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Dandelion Daily Sync</h2>");
            out.println("            <p class=\"aira-meta\">This Topic Space syncs to its own Dandelion workspace with"
                    + " its own API key. Configure API access and manage the outbound sync queue.</p>");
            if (message != null) {
                out.println("            <div class=\"aira-alert aira-alert--success\"><p>" + escapeHtml(message)
                        + "</p></div>");
            }
            if (errorMessage != null) {
                out.println("            <div class=\"aira-alert aira-alert--danger\"><p><strong>Error:</strong> "
                        + escapeHtml(errorMessage) + "</p></div>");
            }
            if (processResult != null && processResult.getMessage() == null) {
                out.println("            <p class=\"aira-meta\">Fetched " + processResult.getTotalFetched()
                        + " item(s) this run.</p>");
            }

            out.println("            <form class=\"aira-form\" action=\"" + escapeHtml(action) + "\" method=\"post\">");
            out.println("              <input type=\"hidden\" name=\"action\" value=\"save-config\" />");
            out.println("              <label class=\"aira-radio\"><input type=\"checkbox\" name=\"syncEnabled\""
                    + (Boolean.TRUE.equals(config.getSyncEnabled()) ? " checked" : "") + " /> Enable sync</label>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"apiEndpoint\">API Endpoint</label>");
            out.println("                <input class=\"aira-input\" id=\"apiEndpoint\" name=\"apiEndpoint\""
                    + " type=\"text\" value=\"" + escapeHtml(orEmpty(config.getApiEndpoint())) + "\" />");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"apiKey\">API Key</label>");
            out.println("                <input class=\"aira-input\" id=\"apiKey\" name=\"apiKey\" type=\"text\""
                    + " value=\"" + escapeHtml(orEmpty(config.getApiKey())) + "\" />");
            out.println("              </div>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Save"
                    + " Settings</button>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");

            out.println("          <section class=\"aira-panel\">");
            out.println("            <h3 class=\"aira-subsection-title\">Queue Status</h3>");
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Status</th><th>Count</th></tr></thead>");
            out.println("              <tbody>");
            for (DandelionSyncQueueItem.QueueStatus status : DandelionSyncQueueItem.QueueStatus.values()) {
                out.println("                <tr><td>" + escapeHtml(status.name()) + "</td><td>"
                        + counts.getOrDefault(status, 0L) + "</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("            <div class=\"aira-action-group\">");
            printActionButton(out, action, "process-now", "aira-button--primary", "Process Pending Now");
            printActionButton(out, action, "requeue-projects", "aira-button--secondary", "Requeue All Projects");
            printActionButton(out, action, "requeue-failures", "aira-button--secondary",
                    "Requeue Failed (Safe Order)");
            printActionButton(out, action, "full-sync", "aira-button--secondary", "Queue Full Sync");
            out.println("            </div>");
            out.println("            <p class=\"aira-meta\">Project replay resets all project queue rows in this Topic"
                    + " Space to pending so project details and project tags can be resent.</p>");

            out.println("            <h3 class=\"aira-subsection-title\">Recent Failures</h3>");
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>ID</th><th>Entity</th><th>Operation</th><th>Attempts</th>"
                    + "<th>Error</th></tr></thead>");
            out.println("              <tbody>");
            if (failures.isEmpty()) {
                out.println("                <tr><td colspan=\"5\">No failed sync items.</td></tr>");
            }
            for (DandelionSyncQueueItem item : failures) {
                out.println("                <tr><td>" + item.getSyncQueueId() + "</td><td>"
                        + escapeHtml(item.getEntityType().name()) + "</td><td>"
                        + escapeHtml(item.getOperation().name()) + "</td><td>" + item.getAttemptCount() + "</td><td>"
                        + escapeHtml(orEmpty(item.getLastError())) + "</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    private void printActionButton(PrintWriter out, String action, String value, String buttonClass, String label) {
        out.println("              <form method=\"post\" action=\"" + escapeHtml(action) + "\">"
                + "<input type=\"hidden\" name=\"action\" value=\"" + value + "\" />"
                + "<button class=\"aira-button " + buttonClass + "\" type=\"submit\">" + escapeHtml(label)
                + "</button></form>");
    }
}
