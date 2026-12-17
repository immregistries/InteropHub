package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.parseIntOrNull;
import static org.airahub.interophub.servlet.AdminSpacePage.parseLong;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.airahub.interophub.dao.EsCampaignDao;
import org.airahub.interophub.model.EsCampaign;
import org.airahub.interophub.service.EsTopicImportService;
import org.airahub.interophub.service.EsTopicImportService.ImportResult;

/**
 * Topic import inside a Topic Space ({@code /admin/spaces/{code}/import}): paste one JSON object per line to
 * add or update this space's topics, and optionally assign them to a campaign. The space is the one in the URL.
 * Campaigns are still listed across all spaces until they become per-space (admin reorganization Phase 2,
 * second part).
 */
final class AdminSpaceImportPage implements AdminSpacePage.Handler {

    private final EsCampaignDao campaignDao = new EsCampaignDao();
    private final EsTopicImportService importService = new EsTopicImportService();

    @Override
    public void get(AdminSpacePage page) throws IOException {
        renderForm(page, null, null);
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        String jsonLines = page.request.getParameter("jsonLines");
        if (jsonLines == null || jsonLines.isBlank()) {
            renderForm(page, "JSON input is required.", jsonLines);
            return;
        }
        Integer tablesPerSet = parseIntOrNull(page.param("tablesPerSet"));
        try {
            ImportResult result = importService.importLines(jsonLines, parseLong(page.param("campaignId")),
                    page.param("newCampaignCode"), page.param("newCampaignName"), page.adminUser.getUserId(),
                    tablesPerSet == null || tablesPerSet < 1 ? 1 : tablesPerSet, page.space.getSpaceCode());
            renderResult(page, result);
        } catch (IllegalArgumentException ex) {
            renderForm(page, ex.getMessage(), jsonLines);
        }
    }

    private void renderForm(AdminSpacePage page, String errorMessage, String jsonLines) throws IOException {
        List<EsCampaign> campaigns = campaignDao.findAllOrdered();
        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Import Topics</h2>");
            out.println("            <p class=\"aira-meta\">Paste one JSON object per line. Topics in "
                    + escapeHtml(page.spaceName()) + " are added or updated; nothing is deleted, and topics in other"
                    + " Topic Spaces are never touched or moved.</p>");
            if (errorMessage != null) {
                out.println("            <div class=\"aira-alert aira-alert--danger\"><p><strong>Error:</strong> "
                        + escapeHtml(errorMessage) + "</p></div>");
            }
            out.println("            <form class=\"aira-form\" action=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.IMPORT)) + "\" method=\"post\">");
            out.println("              <h3 class=\"aira-subsection-title\">Campaign Assignment (optional)</h3>");
            out.println("              <p class=\"aira-meta\">Leave these blank to import topics without touching any"
                    + " campaign. Otherwise select an existing campaign, or enter a new campaign code and name to"
                    + " create one. If both are provided, the new campaign wins.</p>");
            out.println("              <div class=\"aira-alert aira-alert--warning\"><p><strong>Draft campaigns are"
                    + " reset:</strong> importing into a DRAFT campaign first deletes all of its interests, comments,"
                    + " subscriptions and topic assignments, then rebuilds assignments from <code>set</code> and"
                    + " <code>displayOrder</code>. Assignments for non-draft campaigns are left unchanged.</p></div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"campaignId\">Existing Campaign</label>");
            out.println("                <select class=\"aira-select\" id=\"campaignId\" name=\"campaignId\">");
            out.println("                  <option value=\"\">(none)</option>");
            for (EsCampaign campaign : campaigns) {
                out.println("                  <option value=\"" + campaign.getEsCampaignId() + "\">"
                        + escapeHtml(campaign.getCampaignCode() + " — " + campaign.getCampaignName()) + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"newCampaignCode\">New Campaign Code</label>");
            out.println("                <input class=\"aira-input\" id=\"newCampaignCode\" name=\"newCampaignCode\""
                    + " type=\"text\" />");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"newCampaignName\">New Campaign Name</label>");
            out.println("                <input class=\"aira-input\" id=\"newCampaignName\" name=\"newCampaignName\""
                    + " type=\"text\" />");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"tablesPerSet\">Tables per Set</label>");
            out.println("                <input class=\"aira-input\" id=\"tablesPerSet\" name=\"tablesPerSet\""
                    + " type=\"number\" min=\"1\" value=\"1\" style=\"width:6em\" />");
            out.println("                <p class=\"aira-field-help\">Only used with a campaign. One"
                    + " <code>es_campaign_topic</code> row is created per table (1 through this number).</p>");
            out.println("              </div>");

            out.println("              <h3 class=\"aira-subsection-title\">JSON Lines</h3>");
            out.println("              <p class=\"aira-meta\">Required fields per line: <code>topicCode</code>,"
                    + " <code>topicName</code>. Optional: <code>topicSummary</code> (max 300 characters),"
                    + " <code>description</code>, <code>searchKeywords</code>, <code>topicEmoji</code>,"
                    + " <code>neighborhood</code>, <code>priorityIis</code>, <code>priorityEhr</code>,"
                    + " <code>priorityCdc</code>, <code>stage</code>, <code>path</code>, <code>status</code> (ACTIVE,"
                    + " ARCHIVED or RETIRED), <code>policyStatus</code>, <code>topicType</code>,"
                    + " <code>confluenceUrl</code>. Campaign only: <code>displayOrder</code>, <code>set</code>.</p>");
            out.println("              <p class=\"aira-meta\">For existing topics, a field left out of the line is left"
                    + " unchanged. To clear a field, include it as <code>null</code> or <code>\"\"</code>.</p>");
            out.println("              <p class=\"aira-meta\"><code>neighborhood</code> is one active neighborhood"
                    + " name, or a comma-separated list of them, from this Topic Space.</p>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"jsonLines\">One JSON object per line</label>");
            out.println("                <textarea class=\"aira-textarea\" id=\"jsonLines\" name=\"jsonLines\""
                    + " rows=\"20\" style=\"width:100%;font-family:monospace\">" + escapeHtml(orEmpty(jsonLines))
                    + "</textarea>");
            out.println("              </div>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Import"
                    + "</button>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");
        });
    }

    private void renderResult(AdminSpacePage page, ImportResult result) throws IOException {
        String contextPath = page.contextPath();
        page.render("Import Result", null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Import Result</h2>");
            if (result.getErrorMessage() != null) {
                out.println("            <div class=\"aira-alert aira-alert--danger\"><p><strong>Stopped at line "
                        + result.getErrorLine() + ":</strong> " + escapeHtml(result.getErrorMessage())
                        + "</p></div>");
            } else {
                out.println("            <div class=\"aira-alert aira-alert--success\"><p>Import completed"
                        + " successfully.</p></div>");
            }
            if (result.hasCampaign()) {
                out.println("            <p>Campaign: <strong>" + escapeHtml(orEmpty(result.getCampaignCode()))
                        + "</strong> &mdash; " + escapeHtml(orEmpty(result.getCampaignName())) + "</p>");
            } else {
                out.println("            <p>Campaign: <strong>(none)</strong> &mdash; topics only</p>");
            }
            out.println("            <p>Lines processed: <strong>" + result.getLinesProcessed() + "</strong></p>");
            out.println("            <p>Topics &mdash; inserted: <strong>" + result.getTopicsInserted()
                    + "</strong> | updated: <strong>" + result.getTopicsUpdated() + "</strong></p>");
            if (result.isCampaignAssignmentsRebuilt()) {
                out.println("            <p>Campaign topics &mdash; inserted: <strong>"
                        + result.getCampaignTopicsInserted() + "</strong> | updated: <strong>"
                        + result.getCampaignTopicsUpdated() + "</strong></p>");
            }
            if (result.getCampaignFieldsIgnored() > 0) {
                String reason = result.hasCampaign()
                        ? "the campaign is not in DRAFT status, so its assignments were not changed"
                        : "no campaign was selected";
                out.println("            <p>Lines with <code>set</code> or <code>displayOrder</code> ignored because "
                        + reason + ": <strong>" + result.getCampaignFieldsIgnored() + "</strong></p>");
            }
            if (result.getDuplicateTopicCodes() > 0) {
                out.println("            <p>Duplicate topic codes in paste (last write wins): <strong>"
                        + result.getDuplicateTopicCodes() + "</strong></p>");
            }
            out.println("            <div class=\"aira-action-group\">");
            if (result.getCampaignCode() != null && !result.getCampaignCode().isBlank()) {
                out.println("              <a class=\"aira-button aira-button--primary\" href=\"" + contextPath
                        + "/admin/es/campaigns/detail?campaignCode="
                        + escapeHtml(URLEncoder.encode(result.getCampaignCode(), StandardCharsets.UTF_8))
                        + "\">View Campaign Details</a>");
            }
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.TOPICS)) + "\">View Topics</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.IMPORT)) + "\">Import Another Batch</a>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }
}
