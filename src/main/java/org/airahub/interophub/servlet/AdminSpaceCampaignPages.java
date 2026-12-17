package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.parseLong;
import static org.airahub.interophub.servlet.AdminSpacePage.printError;
import static org.airahub.interophub.servlet.AdminSpacePage.trimToNull;

import java.io.IOException;
import java.io.PrintWriter;
import java.text.DecimalFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.airahub.interophub.dao.EsCampaignDao;
import org.airahub.interophub.dao.EsCampaignMeetingBrowseRow;
import org.airahub.interophub.dao.EsCampaignRegistrationDao;
import org.airahub.interophub.dao.EsCampaignTopicDao;
import org.airahub.interophub.dao.EsCommentDao;
import org.airahub.interophub.dao.EsTopicCurationDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicReviewDao;
import org.airahub.interophub.model.EsCampaign;
import org.airahub.interophub.model.EsCampaignTopic;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicCuration;
import org.airahub.interophub.service.EsTopicReviewService;
import org.airahub.interophub.service.PublicUrlService;

/**
 * Campaigns inside a Topic Space; a campaign belongs to one space (admin reorganization, decision 5.1).
 * <ul>
 * <li>{@code /admin/spaces/{code}/campaigns}: the space's campaigns.</li>
 * <li>{@code .../campaigns/new}: create one, with a one-time import of a source topic's curated topics.</li>
 * <li>{@code .../campaigns/{campaignCode}}: one campaign, with its links, tables and meeting links.</li>
 * <li>{@code .../{campaignCode}/edit}, {@code .../results} (review results) and {@code .../display} (the
 * full-screen registration display, {@link AdminSpaceCampaignDisplayPage}).</li>
 * </ul>
 * A campaign from another space is not found here.
 */
final class AdminSpaceCampaignPages implements AdminSpacePage.Handler {

    static final String NEW = "new";
    private static final String EDIT = "edit";
    private static final String RESULTS = "results";
    private static final String DISPLAY = "display";
    private static final DateTimeFormatter INPUT_DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final EsCampaignDao campaignDao = new EsCampaignDao();
    private final EsCampaignTopicDao campaignTopicDao = new EsCampaignTopicDao();
    private final EsCampaignRegistrationDao registrationDao = new EsCampaignRegistrationDao();
    private final EsTopicDao topicDao = new EsTopicDao();
    private final EsTopicCurationDao topicCurationDao = new EsTopicCurationDao();
    private final EsTopicReviewService reviewService = new EsTopicReviewService();
    private final EsCommentDao commentDao = new EsCommentDao();
    private final PublicUrlService publicUrlService = new PublicUrlService();
    private final AdminSpaceCampaignDisplayPage displayPage = new AdminSpaceCampaignDisplayPage();

    /** Path suffix (after the campaigns tab) of a campaign page; {@code sub} is null for its main page. */
    static String campaignSuffix(String campaignCode, String sub) {
        String encoded = AdminSpaceMeetingPages.encodePathSegment(orEmpty(campaignCode));
        return sub == null ? encoded : encoded + "/" + sub;
    }

    @Override
    public void get(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            renderList(page);
            return;
        }
        if (NEW.equals(page.rest.get(0)) && page.rest.size() == 1) {
            renderCreateForm(page, null, null, null, null);
            return;
        }
        EsCampaign campaign = findInSpace(page, page.rest.get(0));
        if (campaign == null) {
            page.notFound();
            return;
        }
        String sub = page.rest.size() > 1 ? page.rest.get(1) : null;
        if (sub == null) {
            renderDetail(page, campaign);
        } else if (EDIT.equals(sub)) {
            renderEditForm(page, campaign, null);
        } else if (RESULTS.equals(sub)) {
            renderResults(page, campaign);
        } else if (DISPLAY.equals(sub)) {
            displayPage.get(page, campaign);
        } else {
            page.notFound();
        }
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            page.notFound();
            return;
        }
        if (NEW.equals(page.rest.get(0)) && page.rest.size() == 1) {
            handleCreate(page);
            return;
        }
        EsCampaign campaign = findInSpace(page, page.rest.get(0));
        String sub = page.rest.size() > 1 ? page.rest.get(1) : null;
        if (campaign == null || sub == null) {
            page.notFound();
            return;
        }
        if (EDIT.equals(sub)) {
            handleEdit(page, campaign);
        } else if (DISPLAY.equals(sub)) {
            displayPage.post(page, campaign);
        } else {
            page.notFound();
        }
    }

    /** A campaign, if its code matches exactly and it belongs to this space. */
    private EsCampaign findInSpace(AdminSpacePage page, String code) {
        return campaignDao.findByCampaignCode(code)
                .filter(c -> code.equals(c.getCampaignCode()) && page.spaceId().equals(c.getEsTopicSpaceId()))
                .orElse(null);
    }

    // ---------------------------------------------------------------- create

    private void handleCreate(AdminSpacePage page) throws IOException {
        String campaignCode = page.param("newCampaignCode");
        String campaignName = page.param("newCampaignName");
        Long sourceTopicId = parseLong(page.param("sourceTopicId"));
        if (campaignCode == null) {
            renderCreateForm(page, "New Campaign Code is required.", campaignCode, campaignName, sourceTopicId);
            return;
        }
        if (campaignName == null) {
            renderCreateForm(page, "New Campaign Name is required.", campaignCode, campaignName, sourceTopicId);
            return;
        }
        if (NEW.equalsIgnoreCase(campaignCode) || campaignCode.contains("/")) {
            renderCreateForm(page, "That campaign code can't be used.", campaignCode, campaignName, sourceTopicId);
            return;
        }
        if (sourceTopicId == null) {
            renderCreateForm(page, "Source topic is required.", campaignCode, campaignName, null);
            return;
        }
        if (campaignDao.findByCampaignCode(campaignCode).isPresent()) {
            renderCreateForm(page, "A campaign with that code already exists.", campaignCode, campaignName,
                    sourceTopicId);
            return;
        }
        EsTopic sourceTopic = topicDao.findById(sourceTopicId)
                .filter(t -> t.getStatus() == EsTopic.EsTopicStatus.ACTIVE && page.spaceId().equals(t.getEsTopicSpaceId()))
                .orElse(null);
        if (sourceTopic == null) {
            renderCreateForm(page, "The source topic was not found, is not active, or is in another Topic Space.",
                    campaignCode, campaignName, sourceTopicId);
            return;
        }

        EsCampaign campaign = new EsCampaign();
        campaign.setCampaignCode(campaignCode);
        campaign.setCampaignName(campaignName);
        campaign.setCreatedByUserId(page.adminUser.getUserId());
        campaign.setEsTopicSpaceId(page.spaceId());
        campaign = campaignDao.saveOrUpdate(campaign);

        List<EsTopicCuration> curatedEntries = topicCurationDao.findByCuratorTopicId(sourceTopicId);
        Map<Long, Integer> curatedTopicDisplayOrder = new LinkedHashMap<>();
        int skippedSourceTopic = 0;
        int duplicateCuratedTopicRows = 0;
        for (EsTopicCuration entry : curatedEntries) {
            Long curatedTopicId = entry.getCuratedTopicId();
            if (curatedTopicId == null) {
                continue;
            }
            if (curatedTopicId.equals(sourceTopicId)) {
                skippedSourceTopic++;
                continue;
            }
            int displayOrder = entry.getDisplayOrder() == null ? 0 : entry.getDisplayOrder();
            Integer existing = curatedTopicDisplayOrder.get(curatedTopicId);
            if (existing == null) {
                curatedTopicDisplayOrder.put(curatedTopicId, displayOrder);
            } else {
                duplicateCuratedTopicRows++;
                curatedTopicDisplayOrder.put(curatedTopicId, Math.min(existing, displayOrder));
            }
        }
        int topicsImported = 0;
        int topicsUpdated = 0;
        for (Map.Entry<Long, Integer> curatedTopic : curatedTopicDisplayOrder.entrySet()) {
            EsCampaignTopic campaignTopic = campaignTopicDao
                    .findByCampaignIdAndTopicIdAndTableNo(campaign.getEsCampaignId(), curatedTopic.getKey(), 1)
                    .orElse(null);
            boolean isNew = campaignTopic == null;
            if (isNew) {
                campaignTopic = new EsCampaignTopic();
                campaignTopic.setEsCampaignId(campaign.getEsCampaignId());
                campaignTopic.setEsTopicId(curatedTopic.getKey());
                campaignTopic.setTableNo(1);
            }
            campaignTopic.setTopicSetNo(1);
            campaignTopic.setDisplayOrder(curatedTopic.getValue());
            campaignTopicDao.saveOrUpdate(campaignTopic);
            if (isNew) {
                topicsImported++;
            } else {
                topicsUpdated++;
            }
        }
        renderCreateResult(page, campaign, sourceTopic, curatedEntries.size(), topicsImported, topicsUpdated,
                skippedSourceTopic, duplicateCuratedTopicRows);
    }

    private void renderCreateForm(AdminSpacePage page, String errorMessage, String campaignCode, String campaignName,
            Long selectedSourceTopicId) throws IOException {
        List<EsTopic> sourceTopics = topicDao.findActiveBySpaceIdOrderByTopicName(page.spaceId());
        page.render("New Campaign", null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Create New Campaign</h2>");
            out.println("            <p class=\"aira-meta\">Create a campaign in this Topic Space and do a one-time"
                    + " import of the curated topics of a source topic. To load topics from a file instead, use <a"
                    + " class=\"aira-inline-link\" href=\"" + escapeHtml(page.href(AdminSpacesServlet.Tab.IMPORT))
                    + "\">Import</a>.</p>");
            printError(out, errorMessage);
            out.println("            <form class=\"aira-form\" method=\"post\" action=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, NEW)) + "\">");
            printInput(out, "newCampaignCode", "New Campaign Code", campaignCode, true);
            printInput(out, "newCampaignName", "New Campaign Name", campaignName, true);
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"sourceTopicId\">Source topic</label>");
            out.println("                <select class=\"aira-select\" id=\"sourceTopicId\" name=\"sourceTopicId\" required>");
            out.println("                  <option value=\"\">(select a topic)</option>");
            for (EsTopic topic : sourceTopics) {
                boolean selected = topic.getEsTopicId().equals(selectedSourceTopicId);
                out.println("                  <option value=\"" + topic.getEsTopicId() + "\""
                        + (selected ? " selected" : "") + ">"
                        + escapeHtml(topic.getTopicCode() + " — " + topic.getTopicName()) + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");
            out.println("              <p class=\"aira-meta\">This is a one-time import. Curated child topics are copied"
                    + " into <code>es_campaign_topic</code> with <code>table_no=1</code> and"
                    + " <code>topic_set_no=1</code>. The source topic itself is not imported.</p>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Create Campaign</button>");
            out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS)) + "\">Cancel</a>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");
        });
    }

    private void renderCreateResult(AdminSpacePage page, EsCampaign campaign, EsTopic sourceTopic,
            int curatedRowsFound, int topicsImported, int topicsUpdated, int skippedSourceTopic,
            int duplicateCuratedTopicRows) throws IOException {
        page.render("Campaign Created", null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Campaign Created</h2>");
            out.println("            <div class=\"aira-alert aira-alert--success\"><p><strong>"
                    + escapeHtml(campaign.getCampaignCode()) + "</strong> &mdash; "
                    + escapeHtml(campaign.getCampaignName()) + "</p></div>");
            out.println("            <p>Source topic: <strong>" + escapeHtml(sourceTopic.getTopicCode())
                    + "</strong> &mdash; " + escapeHtml(sourceTopic.getTopicName()) + "</p>");
            out.println("            <p>Curation rows found: <strong>" + curatedRowsFound + "</strong></p>");
            out.println("            <p>Campaign topics imported: <strong>" + topicsImported + "</strong></p>");
            if (topicsUpdated > 0) {
                out.println("            <p>Campaign topics updated: <strong>" + topicsUpdated + "</strong></p>");
            }
            if (skippedSourceTopic > 0) {
                out.println("            <p>Skipped source-topic rows: <strong>" + skippedSourceTopic + "</strong></p>");
            }
            if (duplicateCuratedTopicRows > 0) {
                out.println("            <p>Duplicate curated-topic rows merged: <strong>" + duplicateCuratedTopicRows
                        + "</strong></p>");
            }
            if (topicsImported == 0 && topicsUpdated == 0) {
                out.println("            <p class=\"aira-meta\">No curated child topics were imported. The campaign was"
                        + " created successfully.</p>");
            }
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS,
                            campaignSuffix(campaign.getCampaignCode(), null)))
                    + "\">View Campaign Details</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS)) + "\">Back to Campaigns</a>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    // ---------------------------------------------------------------- list and detail

    private void renderList(AdminSpacePage page) throws IOException {
        List<EsCampaign> campaigns = campaignDao.findBySpaceIdOrdered(page.spaceId());
        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Campaigns</h2>");
            out.println("            <p class=\"aira-meta\">Review campaigns run on this Topic Space's topics. Open a"
                    + " campaign for its registration display, review instruments and results.</p>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, NEW)) + "\">Create New Campaign</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.IMPORT)) + "\">Import Topics</a>");
            out.println("            </div>");
            if (campaigns.isEmpty()) {
                out.println("            <p class=\"aira-meta\">No campaigns in this Topic Space.</p>");
            } else {
                out.println("            <div class=\"aira-table-wrap\">");
                out.println("            <table class=\"aira-table\">");
                out.println("              <thead><tr><th>Campaign Code</th><th>Campaign Name</th><th>Status</th>"
                        + "<th>Topics</th><th>Registrations</th><th>Review</th><th>Results</th></tr></thead>");
                out.println("              <tbody>");
                for (EsCampaign c : campaigns) {
                    String code = c.getCampaignCode();
                    out.println("                <tr>");
                    out.println("                  <td>" + escapeHtml(code) + "</td>");
                    out.println("                  <td><a class=\"aira-inline-link\" href=\""
                            + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, null))) + "\">"
                            + escapeHtml(c.getCampaignName()) + "</a></td>");
                    out.println("                  <td>" + escapeHtml(String.valueOf(c.getStatus())) + "</td>");
                    out.println("                  <td>" + campaignTopicDao.countByCampaignId(c.getEsCampaignId()) + "</td>");
                    out.println("                  <td>" + registrationDao.countByCampaignId(c.getEsCampaignId()) + "</td>");
                    out.println("                  <td><a class=\"aira-inline-link\" href=\"" + page.contextPath()
                            + "/es/review/" + escapeHtml(AdminSpaceMeetingPages.encodePathSegment(code))
                            + "\">Open Review</a></td>");
                    out.println("                  <td><a class=\"aira-inline-link\" href=\""
                            + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, RESULTS)))
                            + "\">View Results</a></td>");
                    out.println("                </tr>");
                }
                out.println("              </tbody>");
                out.println("            </table>");
                out.println("            </div>");
            }
            out.println("          </section>");
        });
    }

    private void renderDetail(AdminSpacePage page, EsCampaign campaign) throws IOException {
        String contextPath = page.contextPath();
        Long campaignId = campaign.getEsCampaignId();
        String code = campaign.getCampaignCode();
        String encodedCode = AdminSpaceMeetingPages.encodePathSegment(code);
        long topicCount = campaignTopicDao.countByCampaignId(campaignId);
        long regCount = registrationDao.countByCampaignId(campaignId);
        List<Integer> tableNos = campaignTopicDao.findDistinctTableNosByCampaignId(campaignId);
        String detailPath = page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, null))
                .substring(contextPath.length());
        String registrationPath = "/register/" + encodedCode;
        String hubPath = "/register/complete/" + encodedCode;
        String registrationAbsoluteUrl = publicUrlService.resolveExternalUrl(registrationPath);
        String hubAbsoluteUrl = publicUrlService.resolveExternalUrl(hubPath);
        String registrationQrUrl = AdminSpaceMeetingPages.buildQrPageUrl(contextPath, registrationPath,
                "Registration page", detailPath);
        String hubQrUrl = AdminSpaceMeetingPages.buildQrPageUrl(contextPath, hubPath, "Registration complete hub",
                detailPath);
        List<EsCampaignMeetingBrowseRow> meetingRows = campaignTopicDao.findActiveMeetingRowsByCampaignIdOrdered(campaignId);
        boolean saved = "1".equals(page.request.getParameter("saved"));

        page.render(orEmpty(campaign.getCampaignName()), null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(campaign.getCampaignName()) + "</h2>");
            if (saved) {
                out.println("            <div class=\"aira-alert aira-alert--success\"><p>Campaign changes saved.</p></div>");
            }
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <tbody>");
            out.println("                <tr><th>Campaign Code</th><td>" + escapeHtml(code) + "</td></tr>");
            out.println("                <tr><th>Status</th><td>" + escapeHtml(String.valueOf(campaign.getStatus()))
                    + "</td></tr>");
            out.println("                <tr><th>Current Round</th><td>" + campaign.getCurrentRoundNo() + "</td></tr>");
            out.println("                <tr><th>Total Topics</th><td>" + topicCount + "</td></tr>");
            out.println("                <tr><th>Registrations</th><td>" + regCount + "</td></tr>");
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("            <p><strong>Registration URL:</strong> <a class=\"aira-inline-link\" href=\""
                    + escapeHtml(registrationAbsoluteUrl) + "\">" + escapeHtml(registrationAbsoluteUrl)
                    + "</a> (<a class=\"aira-inline-link\" href=\"" + escapeHtml(registrationQrUrl) + "\">qr code</a>)</p>");
            out.println("            <p><strong>Engagement Hub URL:</strong> <a class=\"aira-inline-link\" href=\""
                    + escapeHtml(hubAbsoluteUrl) + "\">" + escapeHtml(hubAbsoluteUrl)
                    + "</a> (<a class=\"aira-inline-link\" href=\"" + escapeHtml(hubQrUrl) + "\">qr code</a>)</p>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, DISPLAY)))
                    + "\">Registration Display</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\"" + contextPath
                    + "/es/review/" + escapeHtml(encodedCode) + "\">Open Review Instrument</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\"" + contextPath
                    + "/es/cdc-review/" + escapeHtml(encodedCode) + "\">Open CDC Signal Instrument</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, RESULTS)))
                    + "\">Review Results</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, EDIT)))
                    + "\">Edit Campaign</a>");
            out.println("            </div>");

            if (tableNos.isEmpty()) {
                out.println("            <p class=\"aira-meta\">No tables assigned yet. Import topics with a Tables per Set"
                        + " value &gt; 0.</p>");
            } else {
                out.println("            <h3 class=\"aira-subsection-title\">Tables</h3>");
                out.println("            <div class=\"aira-table-wrap\">");
                out.println("            <table class=\"aira-table\">");
                out.println("              <thead><tr><th>Table</th><th>Topics</th><th>Vote</th><th>Results</th></tr></thead>");
                out.println("              <tbody>");
                for (Integer tableNo : tableNos) {
                    String votePath = "/table/" + encodedCode + "/" + tableNo + "?view=vote";
                    String resultsPath = "/table/" + encodedCode + "/" + tableNo + "?view=results";
                    String voteQrUrl = AdminSpaceMeetingPages.buildQrPageUrl(contextPath, votePath,
                            "Table " + tableNo + " Vote", detailPath);
                    String resultsQrUrl = AdminSpaceMeetingPages.buildQrPageUrl(contextPath, resultsPath,
                            "Table " + tableNo + " Results", detailPath);
                    out.println("                <tr>");
                    out.println("                  <td>Table " + tableNo + "</td>");
                    out.println("                  <td>" + campaignTopicDao.countByCampaignIdAndTableNo(campaignId, tableNo)
                            + "</td>");
                    out.println("                  <td><a class=\"aira-inline-link\" href=\""
                            + escapeHtml(contextPath + votePath) + "\">Vote</a> (<a class=\"aira-inline-link\" href=\""
                            + escapeHtml(voteQrUrl) + "\">qr code</a>)</td>");
                    out.println("                  <td><a class=\"aira-inline-link\" href=\""
                            + escapeHtml(contextPath + resultsPath) + "\">Results</a> (<a class=\"aira-inline-link\" href=\""
                            + escapeHtml(resultsQrUrl) + "\">qr code</a>)</td>");
                    out.println("                </tr>");
                }
                out.println("              </tbody>");
                out.println("            </table>");
                out.println("            </div>");
            }

            out.println("            <h3 class=\"aira-subsection-title\">Meeting Registration Links</h3>");
            if (meetingRows.isEmpty()) {
                out.println("            <p class=\"aira-meta\">No active meetings are configured for this campaign.</p>");
            } else {
                out.println("            <div class=\"aira-table-wrap\">");
                out.println("            <table class=\"aira-table\">");
                out.println("              <thead><tr><th>Meeting</th><th>Register for Meeting</th></tr></thead>");
                out.println("              <tbody>");
                for (EsCampaignMeetingBrowseRow row : meetingRows) {
                    if (row.getTopicCode() == null || row.getTopicCode().isBlank()) {
                        continue;
                    }
                    String meetingPath = "/registerForMeeting/" + encodedCode + "/"
                            + AdminSpaceMeetingPages.encodePathSegment(row.getTopicCode());
                    String meetingLabel = row.getMeetingName() == null || row.getMeetingName().isBlank()
                            ? row.getTopicName()
                            : row.getMeetingName();
                    String meetingQrUrl = AdminSpaceMeetingPages.buildQrPageUrl(contextPath, meetingPath,
                            "Meeting registration: " + meetingLabel, detailPath);
                    out.println("                <tr>");
                    out.println("                  <td>" + escapeHtml(meetingLabel) + "</td>");
                    out.println("                  <td><a class=\"aira-inline-link\" href=\""
                            + escapeHtml(publicUrlService.resolveExternalUrl(meetingPath))
                            + "\">Register for Meeting</a> (<a class=\"aira-inline-link\" href=\""
                            + escapeHtml(meetingQrUrl) + "\">qr code</a>)</td>");
                    out.println("                </tr>");
                }
                out.println("              </tbody>");
                out.println("            </table>");
                out.println("            </div>");
            }
            out.println("            <p><a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS)) + "\">Back to Campaigns</a></p>");
            out.println("          </section>");
        });
    }

    // ---------------------------------------------------------------- edit

    private void handleEdit(AdminSpacePage page, EsCampaign campaign) throws IOException {
        String campaignName = page.param("campaignName");
        String campaignType = page.param("campaignType");
        if (campaignName == null) {
            renderEditForm(page, campaign, "Campaign name is required.");
            return;
        }
        if (campaignType == null) {
            renderEditForm(page, campaign, "Campaign type is required.");
            return;
        }
        EsCampaign.CampaignStatus status;
        try {
            status = EsCampaign.CampaignStatus.valueOf(orEmpty(page.param("status")));
        } catch (IllegalArgumentException ex) {
            renderEditForm(page, campaign, "Invalid status value.");
            return;
        }
        Boolean allowTopicComments = parseBooleanSelect(page.param("allowTopicComments"));
        Boolean allowGeneralComments = parseBooleanSelect(page.param("allowGeneralComments"));
        if (allowTopicComments == null || allowGeneralComments == null) {
            renderEditForm(page, campaign, "Invalid comment setting.");
            return;
        }
        LocalDateTime startAt;
        LocalDateTime endAt;
        try {
            startAt = parseDateTimeInput(page.param("startAt"));
            endAt = parseDateTimeInput(page.param("endAt"));
        } catch (DateTimeParseException ex) {
            renderEditForm(page, campaign, "Start At and End At must be valid dates and times.");
            return;
        }
        if (startAt != null && endAt != null && endAt.isBefore(startAt)) {
            renderEditForm(page, campaign, "End At must be after Start At.");
            return;
        }
        campaign.setCampaignName(campaignName);
        campaign.setDescription(page.param("description"));
        campaign.setCampaignType(campaignType);
        campaign.setStatus(status);
        campaign.setAllowTopicComments(allowTopicComments);
        campaign.setAllowGeneralComments(allowGeneralComments);
        campaign.setStartAt(startAt);
        campaign.setEndAt(endAt);
        campaignDao.saveOrUpdate(campaign);
        page.redirect(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(campaign.getCampaignCode(), null), "saved=1");
    }

    private void renderEditForm(AdminSpacePage page, EsCampaign campaign, String errorMessage) throws IOException {
        String code = campaign.getCampaignCode();
        page.render("Edit " + orEmpty(campaign.getCampaignName()), null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Edit Campaign</h2>");
            printError(out, errorMessage);
            out.println("            <form class=\"aira-form\" method=\"post\" action=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, EDIT))) + "\">");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"campaignCode\">Campaign Code</label>");
            out.println("                <input class=\"aira-input\" id=\"campaignCode\" type=\"text\" value=\""
                    + escapeHtml(code) + "\" disabled />");
            out.println("              </div>");
            printInput(out, "campaignName", "Campaign Name", campaign.getCampaignName(), true);
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"description\">Description</label>");
            out.println("                <textarea class=\"aira-textarea\" id=\"description\" name=\"description\" rows=\"4\">"
                    + escapeHtml(orEmpty(campaign.getDescription())) + "</textarea>");
            out.println("              </div>");
            printInput(out, "campaignType", "Campaign Type", campaign.getCampaignType(), true);
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"status\">Status</label>");
            out.println("                <select class=\"aira-select\" id=\"status\" name=\"status\" required>");
            for (EsCampaign.CampaignStatus status : EsCampaign.CampaignStatus.values()) {
                out.println("                  <option value=\"" + status.name() + "\""
                        + (status == campaign.getStatus() ? " selected" : "") + ">" + status.name() + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");
            printYesNo(out, "allowTopicComments", "Allow Topic Comments", campaign.getAllowTopicComments());
            printYesNo(out, "allowGeneralComments", "Allow General Comments", campaign.getAllowGeneralComments());
            printDateTime(out, "startAt", "Start At", campaign.getStartAt());
            printDateTime(out, "endAt", "End At", campaign.getEndAt());
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Save Campaign</button>");
            out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(code, null)))
                    + "\">Cancel</a>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");
        });
    }

    // ---------------------------------------------------------------- review results

    private void renderResults(AdminSpacePage page, EsCampaign campaign) throws IOException {
        Long campaignId = campaign.getEsCampaignId();
        List<EsTopicReviewDao.ResponderRow> responders = reviewService.findResponders(campaignId);
        List<EsTopicReviewDao.TopicSummaryRow> summaryRows = reviewService.findTopicSummary(campaignId);
        Map<Long, Long> commentCountByTopicId = new HashMap<>();
        for (EsCommentDao.TopicCommentCountRow row : commentDao.findTopicCommentCountsByCampaignId(campaignId)) {
            if (row.getEsTopicId() != null) {
                commentCountByTopicId.put(row.getEsTopicId(), row.getCommentCount());
            }
        }
        DecimalFormat scoreFormat = new DecimalFormat("0.00");
        String contextPath = page.contextPath();
        page.render("Review Results", null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Review Results</h2>");
            out.println("            <p class=\"aira-meta\"><strong>Campaign:</strong> <a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.CAMPAIGNS, campaignSuffix(campaign.getCampaignCode(),
                            null)))
                    + "\">" + escapeHtml(orEmpty(campaign.getCampaignName())) + "</a> ("
                    + escapeHtml(orEmpty(campaign.getCampaignCode())) + ")</p>");
            out.println("            <p><a class=\"aira-inline-link\" href=\"" + contextPath + "/es/review/"
                    + escapeHtml(AdminSpaceMeetingPages.encodePathSegment(orEmpty(campaign.getCampaignCode())))
                    + "\">Open Review Instrument</a></p>");
            out.println("            <h3 class=\"aira-subsection-title\">Summary</h3>");
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <tbody>");
            out.println("                <tr><th>Responders</th><td>" + responders.size() + "</td></tr>");
            out.println("                <tr><th>Topics Considered</th><td>" + summaryRows.size() + "</td></tr>");
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("            <h3 class=\"aira-subsection-title\">Who Has Responded</h3>");
            if (responders.isEmpty()) {
                out.println("            <p class=\"aira-meta\">No responses yet.</p>");
            } else {
                out.println("            <p>" + escapeHtml(responders.stream()
                        .map(AdminSpaceCampaignPages::responderLabel)
                        .collect(Collectors.joining(", "))) + "</p>");
            }
            out.println("            <h3 class=\"aira-subsection-title\">Ranked Topics</h3>");
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Rank</th><th>Topic</th><th>Average Score</th><th>Reviews</th>"
                    + "<th>3+</th><th>4+</th><th>Comments</th></tr></thead>");
            out.println("              <tbody>");
            if (summaryRows.isEmpty()) {
                out.println("                <tr><td colspan=\"7\">No topics available.</td></tr>");
            }
            int rank = 1;
            for (EsTopicReviewDao.TopicSummaryRow row : summaryRows) {
                String avgText = row.getAverageScore() == null ? "--" : scoreFormat.format(row.getAverageScore());
                out.println("                <tr>");
                out.println("                  <td>" + rank++ + "</td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\"" + contextPath + "/es/topic/"
                        + row.getEsTopicId() + "\">" + escapeHtml(orEmpty(row.getTopicName())) + "</a></td>");
                out.println("                  <td>" + avgText + "</td>");
                out.println("                  <td>" + row.getReviewCount() + "</td>");
                out.println("                  <td>" + row.getCountScore3Plus() + "</td>");
                out.println("                  <td>" + row.getCountScore4Plus() + "</td>");
                out.println("                  <td>" + commentCountByTopicId.getOrDefault(row.getEsTopicId(), 0L) + "</td>");
                out.println("                </tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    private static String responderLabel(EsTopicReviewDao.ResponderRow responder) {
        String display = trimToNull(responder.getFullName());
        if (display == null) {
            display = trimToNull(responder.getEmailNormalized());
        }
        if (display == null) {
            display = trimToNull(responder.getEmail());
        }
        if (display == null) {
            display = "User " + responder.getUserId();
        }
        return display + " (" + responder.getReviewCount() + ")";
    }

    // ---------------------------------------------------------------- form helpers

    private static void printInput(PrintWriter out, String name, String label, String value, boolean required) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <input class=\"aira-input\" id=\"" + name + "\" name=\"" + name
                + "\" type=\"text\" value=\"" + escapeHtml(orEmpty(value)) + "\"" + (required ? " required" : "")
                + " />");
        out.println("              </div>");
    }

    private static void printYesNo(PrintWriter out, String name, String label, Boolean value) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <select class=\"aira-select\" id=\"" + name + "\" name=\"" + name + "\" required>");
        out.println("                  <option value=\"true\"" + (Boolean.TRUE.equals(value) ? " selected" : "")
                + ">Yes</option>");
        out.println("                  <option value=\"false\"" + (Boolean.FALSE.equals(value) ? " selected" : "")
                + ">No</option>");
        out.println("                </select>");
        out.println("              </div>");
    }

    private static void printDateTime(PrintWriter out, String name, String label, LocalDateTime value) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <input class=\"aira-input\" id=\"" + name + "\" name=\"" + name
                + "\" type=\"datetime-local\" value=\""
                + (value == null ? "" : escapeHtml(value.format(INPUT_DATE_TIME_FORMAT))) + "\" />");
        out.println("              </div>");
    }

    private static LocalDateTime parseDateTimeInput(String value) {
        return value == null ? null : LocalDateTime.parse(value, INPUT_DATE_TIME_FORMAT);
    }

    private static Boolean parseBooleanSelect(String value) {
        if ("true".equalsIgnoreCase(value)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value)) {
            return Boolean.FALSE;
        }
        return null;
    }
}
