package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.parseLong;
import static org.airahub.interophub.servlet.AdminSpacePage.printError;
import static org.airahub.interophub.servlet.AdminSpacePage.printSuccess;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.airahub.interophub.dao.EsSurveyResponseDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.EsTopicMeetingSurveyDao;
import org.airahub.interophub.model.EsSurvey;
import org.airahub.interophub.model.EsSurvey.SurveyStatus;
import org.airahub.interophub.model.EsSurveyQuestion.QuestionType;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicMeetingSurvey;
import org.airahub.interophub.model.EsTopicMeetingSurvey.AssignmentStatus;
import org.airahub.interophub.service.EsSurveyService;
import org.airahub.interophub.service.EsSurveyService.QuestionResult;
import org.airahub.interophub.service.EsSurveyService.SurveyResultsData;

/**
 * Survey assignments inside a Topic Space: which survey runs for which of this space's meeting series, and when.
 * {@code /admin/spaces/{code}/survey-assignments} lists them ({@code ?series=} narrows to one series),
 * {@code .../new} creates one, {@code .../{id}} edits one and {@code .../{id}/results} shows its results. The
 * surveys themselves are a library shared by every space ({@code /admin/es/surveys}).
 */
final class AdminSpaceSurveyAssignmentPages implements AdminSpacePage.Handler {

    private static final String NEW = "new";
    private static final String RESULTS = "results";

    private final EsSurveyService surveyService = new EsSurveyService();
    private final EsTopicMeetingDao seriesDao = new EsTopicMeetingDao();
    private final EsTopicMeetingSurveyDao assignmentDao = new EsTopicMeetingSurveyDao();
    private final EsSurveyResponseDao responseDao = new EsSurveyResponseDao();

    @Override
    public void get(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            renderList(page, parseLong(page.param("series")));
            return;
        }
        if (NEW.equals(page.rest.get(0)) && page.rest.size() == 1) {
            renderCreateForm(page, parseLong(page.param("series")), null);
            return;
        }
        EsTopicMeetingSurvey assignment = findInSpace(page, page.rest.get(0));
        if (assignment == null) {
            page.notFound();
            return;
        }
        if (page.rest.size() == 2) {
            if (!RESULTS.equals(page.rest.get(1))) {
                page.notFound();
                return;
            }
            renderResults(page, assignment);
            return;
        }
        renderEditForm(page, assignment, page.request.getParameter("saved") != null ? "Assignment saved." : null,
                null);
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        if (page.rest.size() != 1) {
            page.notFound();
            return;
        }
        if (NEW.equals(page.rest.get(0))) {
            handleCreate(page);
            return;
        }
        EsTopicMeetingSurvey assignment = findInSpace(page, page.rest.get(0));
        if (assignment == null) {
            page.notFound();
            return;
        }
        String startRaw = page.param("startDate");
        String endRaw = page.param("endDate");
        String statusRaw = page.param("status");
        if (startRaw == null || endRaw == null || statusRaw == null) {
            renderEditForm(page, assignment, null, "All fields are required.");
            return;
        }
        try {
            surveyService.updateTopicMeetingSurvey(assignment.getEsTopicMeetingSurveyId(), LocalDate.parse(startRaw),
                    LocalDate.parse(endRaw), AssignmentStatus.valueOf(statusRaw.toUpperCase(Locale.ROOT)));
            page.redirect(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS,
                    String.valueOf(assignment.getEsTopicMeetingSurveyId()), "saved=1");
        } catch (DateTimeParseException ex) {
            renderEditForm(page, assignment, null, "Invalid date format. Use YYYY-MM-DD.");
        } catch (Exception ex) {
            renderEditForm(page, assignment, null, ex.getMessage());
        }
    }

    private void handleCreate(AdminSpacePage page) throws IOException {
        Long seriesId = parseLong(page.param("esTopicMeetingId"));
        Long surveyId = parseLong(page.param("esSurveyId"));
        String startRaw = page.param("startDate");
        String endRaw = page.param("endDate");
        if (AdminSpaceMeetingPages.findSeriesInSpace(page.spaceId(), seriesId).isEmpty()) {
            renderCreateForm(page, null, "Choose one of this Topic Space's meeting series.");
            return;
        }
        if (surveyId == null || startRaw == null || endRaw == null) {
            renderCreateForm(page, seriesId, "All fields are required.");
            return;
        }
        try {
            EsTopicMeetingSurvey created = surveyService.createTopicMeetingSurvey(seriesId, surveyId,
                    LocalDate.parse(startRaw), LocalDate.parse(endRaw), page.adminUser.getUserId());
            page.redirect(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS,
                    String.valueOf(created.getEsTopicMeetingSurveyId()), "saved=1");
        } catch (DateTimeParseException ex) {
            renderCreateForm(page, seriesId, "Invalid date format. Use YYYY-MM-DD.");
        } catch (Exception ex) {
            renderCreateForm(page, seriesId, ex.getMessage());
        }
    }

    /** An assignment, if it exists and its meeting series is in this space. */
    private EsTopicMeetingSurvey findInSpace(AdminSpacePage page, String idPart) {
        Long id = parseLong(idPart);
        if (id == null) {
            return null;
        }
        return surveyService.getTopicMeetingSurvey(id)
                .filter(a -> AdminSpaceMeetingPages.findSeriesInSpace(page.spaceId(), a.getEsTopicMeetingId())
                        .isPresent())
                .orElse(null);
    }

    // ---------------------------------------------------------------- pages

    private void renderList(AdminSpacePage page, Long seriesFilter) throws IOException {
        List<EsTopicMeeting> allSeries = seriesDao.findBySpaceId(page.spaceId());
        EsTopicMeeting chosen = allSeries.stream()
                .filter(s -> s.getEsTopicMeetingId().equals(seriesFilter))
                .findFirst().orElse(null);
        List<Row> rows = new ArrayList<>();
        for (EsTopicMeeting series : chosen == null ? allSeries : List.of(chosen)) {
            for (EsTopicMeetingSurvey assignment : assignmentDao.findByTopicMeetingId(series.getEsTopicMeetingId())) {
                rows.add(new Row(series, assignment));
            }
        }
        String listHref = page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS);
        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Survey Assignments</h2>");
            out.println("            <p class=\"aira-meta\">Which survey runs for which of this Topic Space's meeting"
                    + " series, and when. Surveys and their questions are kept in the "
                    + (page.globalAdmin
                            ? "<a class=\"aira-inline-link\" href=\"" + page.contextPath()
                                    + "/admin/es/surveys\">survey library</a>, shared by every Topic Space.</p>"
                            : "survey library, shared by every Topic Space and managed by InteropHub admins.</p>"));
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, NEW)
                            + (chosen == null ? "" : "?series=" + chosen.getEsTopicMeetingId()))
                    + "\">+ New Assignment</a>");
            out.println("            </div>");
            if (allSeries.size() > 1) {
                out.println("            <form class=\"aira-form\" method=\"get\" action=\"" + escapeHtml(listHref) + "\">");
                out.println("              <div class=\"aira-field\">");
                out.println("                <label for=\"seriesFilter\">Meeting series</label>");
                out.println("                <select class=\"aira-select\" id=\"seriesFilter\" name=\"series\">");
                out.println("                  <option value=\"\">All series</option>");
                for (EsTopicMeeting series : allSeries) {
                    out.println("                  <option value=\"" + series.getEsTopicMeetingId() + "\""
                            + (series == chosen ? " selected" : "") + ">"
                            + escapeHtml(orEmpty(series.getMeetingName())) + "</option>");
                }
                out.println("                </select>");
                out.println("              </div>");
                out.println("              <div class=\"aira-action-group\"><button class=\"aira-button aira-button--secondary\""
                        + " type=\"submit\">Show</button></div>");
                out.println("            </form>");
            }
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Survey</th><th>Meeting series</th><th>Start</th><th>End</th>"
                    + "<th>Status</th><th>Responses</th><th>Actions</th></tr></thead>");
            out.println("              <tbody>");
            for (Row row : rows) {
                EsTopicMeetingSurvey a = row.assignment();
                EsSurvey survey = surveyService.getSurvey(a.getEsSurveyId()).orElse(null);
                String id = String.valueOf(a.getEsTopicMeetingSurveyId());
                long responseCount;
                try {
                    responseCount = responseDao.countByTopicMeetingSurveyId(a.getEsTopicMeetingSurveyId());
                } catch (Exception ex) {
                    responseCount = 0;
                }
                out.println("                <tr>");
                out.println("                  <td>" + escapeHtml(survey != null ? survey.getSurveyName() : "?") + "</td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS,
                                String.valueOf(row.series().getEsTopicMeetingId())))
                        + "\">" + escapeHtml(orEmpty(row.series().getMeetingName())) + "</a></td>");
                out.println("                  <td>" + escapeHtml(String.valueOf(a.getStartDate())) + "</td>");
                out.println("                  <td>" + escapeHtml(String.valueOf(a.getEndDate())) + "</td>");
                out.println("                  <td>" + escapeHtml(a.getStatus() != null ? a.getStatus().name() : "")
                        + "</td>");
                out.println("                  <td>" + responseCount + "</td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, id)) + "\">Edit</a>"
                        + " | <a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, id + "/" + RESULTS))
                        + "\">Results</a></td>");
                out.println("                </tr>");
            }
            if (rows.isEmpty()) {
                out.println("                <tr><td colspan=\"7\">No survey assignments yet.</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    private record Row(EsTopicMeeting series, EsTopicMeetingSurvey assignment) {
    }

    private void renderCreateForm(AdminSpacePage page, Long preselectedSeriesId, String errorMessage)
            throws IOException {
        List<EsSurvey> readySurveys = surveyService.listSurveys().stream()
                .filter(s -> s.getStatus() == SurveyStatus.READY)
                .toList();
        List<EsTopicMeeting> activeSeries = seriesDao.findBySpaceId(page.spaceId()).stream()
                .filter(s -> s.getStatus() == EsTopicMeeting.MeetingStatus.ACTIVE)
                .toList();
        page.render("New Assignment", null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">New Survey Assignment</h2>");
            printError(out, errorMessage);
            if (activeSeries.isEmpty()) {
                out.println("            <p>This Topic Space has no active meeting series. <a class=\"aira-inline-link\""
                        + " href=\"" + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS, NEW))
                        + "\">Start a meeting series</a> first.</p>");
                out.println("          </section>");
                return;
            }
            out.println("            <form class=\"aira-form\" method=\"post\" action=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, NEW)) + "\">");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"esTopicMeetingId\">Meeting series</label>");
            out.println("                <select class=\"aira-select\" id=\"esTopicMeetingId\" name=\"esTopicMeetingId\" required>");
            for (EsTopicMeeting m : activeSeries) {
                boolean selected = m.getEsTopicMeetingId().equals(preselectedSeriesId);
                out.println("                  <option value=\"" + m.getEsTopicMeetingId() + "\""
                        + (selected ? " selected" : "") + ">" + escapeHtml(orEmpty(m.getMeetingName())) + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"esSurveyId\">Survey (READY only)</label>");
            out.println("                <select class=\"aira-select\" id=\"esSurveyId\" name=\"esSurveyId\" required>");
            for (EsSurvey s : readySurveys) {
                out.println("                  <option value=\"" + s.getEsSurveyId() + "\">"
                        + escapeHtml(s.getSurveyName()) + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"startDate\">Start Date</label>");
            out.println("                <input class=\"aira-input\" id=\"startDate\" type=\"date\" name=\"startDate\" required>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"endDate\">End Date</label>");
            out.println("                <input class=\"aira-input\" id=\"endDate\" type=\"date\" name=\"endDate\" required>");
            out.println("              </div>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Create Assignment</button>");
            out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS)) + "\">Cancel</a>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");
        });
    }

    private void renderEditForm(AdminSpacePage page, EsTopicMeetingSurvey assignment, String successMessage,
            String errorMessage) throws IOException {
        EsSurvey survey = surveyService.getSurvey(assignment.getEsSurveyId()).orElse(null);
        EsTopicMeeting series = seriesDao.findById(assignment.getEsTopicMeetingId()).orElse(null);
        String id = String.valueOf(assignment.getEsTopicMeetingSurveyId());
        String surveyName = survey != null ? survey.getSurveyName() : "?";
        page.render(surveyName, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Survey Assignment</h2>");
            out.println("            <p>Survey: <strong>" + escapeHtml(surveyName) + "</strong></p>");
            out.println("            <p>Meeting series: <strong>"
                    + escapeHtml(series != null ? orEmpty(series.getMeetingName()) : "?") + "</strong></p>");
            printSuccess(out, successMessage);
            printError(out, errorMessage);
            out.println("            <form class=\"aira-form\" method=\"post\" action=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, id)) + "\">");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"startDate\">Start Date</label>");
            out.println("                <input class=\"aira-input\" id=\"startDate\" type=\"date\" name=\"startDate\" value=\""
                    + assignment.getStartDate() + "\" required>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"endDate\">End Date</label>");
            out.println("                <input class=\"aira-input\" id=\"endDate\" type=\"date\" name=\"endDate\" value=\""
                    + assignment.getEndDate() + "\" required>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"status\">Status</label>");
            out.println("                <select class=\"aira-select\" id=\"status\" name=\"status\">");
            for (AssignmentStatus s : AssignmentStatus.values()) {
                out.println("                  <option value=\"" + s.name() + "\""
                        + (s == assignment.getStatus() ? " selected" : "") + ">" + s.name() + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Save</button>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("            <p><a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, id + "/" + RESULTS))
                    + "\">View Results</a> &nbsp;|&nbsp; <a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS)) + "\">Back to Assignments</a></p>");
            out.println("          </section>");
        });
    }

    private void renderResults(AdminSpacePage page, EsTopicMeetingSurvey assignment) throws IOException {
        boolean includeAdmin = "true".equals(page.request.getParameter("includeAdmin"));
        String id = String.valueOf(assignment.getEsTopicMeetingSurveyId());
        String resultsHref = page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, id + "/" + RESULTS);
        SurveyResultsData data;
        String loadError = null;
        try {
            data = surveyService.getAggregateResults(assignment.getEsTopicMeetingSurveyId(), includeAdmin);
        } catch (Exception ex) {
            data = null;
            loadError = "Could not load results: " + ex.getMessage();
        }
        SurveyResultsData results = data;
        String error = loadError;
        EsTopicMeeting series = seriesDao.findById(assignment.getEsTopicMeetingId()).orElse(null);
        page.render("Results", null, out -> {
            out.println("          <section class=\"aira-panel\">");
            if (results == null) {
                out.println("            <h2 class=\"aira-section-title\">Survey Results</h2>");
                out.println("            <div class=\"aira-alert aira-alert--danger\"><p>" + escapeHtml(error)
                        + "</p></div>");
            } else {
                out.println("            <h2 class=\"aira-section-title\">Results: "
                        + escapeHtml(results.getSurvey().getSurveyName()) + "</h2>");
                out.println("            <p class=\"aira-meta\">Meeting series: "
                        + escapeHtml(series != null ? orEmpty(series.getMeetingName()) : "?")
                        + " | Window: " + results.getAssignment().getStartDate() + " to "
                        + results.getAssignment().getEndDate() + "</p>");
                out.println("            <form class=\"aira-form\" method=\"get\" action=\"" + escapeHtml(resultsHref) + "\">");
                out.println("              <label class=\"aira-radio\"><input type=\"checkbox\" name=\"includeAdmin\" value=\"true\""
                        + (includeAdmin ? " checked" : "") + " /> Include admin responses</label>");
                out.println("              <div class=\"aira-action-group\">");
                out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Submit</button>");
                out.println("              </div>");
                out.println("            </form>");
                out.println("            <p class=\"aira-meta\"><strong>Total Responses: " + results.getResponseCount()
                        + "</strong></p>");
                if (results.getExcludedAdminCount() > 0) {
                    out.println(includeAdmin
                            ? "            <p class=\"aira-meta\">Showing all responses including "
                                    + results.getExcludedAdminCount() + " admin response(s).</p>"
                            : "            <p class=\"aira-meta\">Note: " + results.getExcludedAdminCount()
                                    + " admin response(s) excluded. Check &#8220;Include admin responses&#8221; to"
                                    + " include them.</p>");
                }
                for (QuestionResult qr : results.getQuestionResults()) {
                    out.println("            <h3 class=\"aira-subsection-title\">Q" + qr.getQuestion().getDisplayOrder()
                            + ": " + escapeHtml(qr.getQuestion().getQuestionText()) + "</h3>");
                    out.println("            <p class=\"aira-meta\">Type: " + qr.getQuestion().getQuestionType().name()
                            + " | Responses: " + qr.getCount() + "</p>");
                    if (qr.getQuestion().getQuestionType() == QuestionType.LIKERT_1_5) {
                        out.println("            <p class=\"aira-meta\">Average: " + String.format("%.2f", qr.getAverage())
                                + "</p>");
                        out.println("            <div class=\"aira-table-wrap\">");
                        out.println("            <table class=\"aira-table\">");
                        out.println("              <thead><tr><th>Rating</th><th>Count</th></tr></thead>");
                        out.println("              <tbody>");
                        for (int i = 1; i <= 5; i++) {
                            out.println("                <tr><td>" + i + "</td><td>"
                                    + qr.getDistribution().getOrDefault(i, 0) + "</td></tr>");
                        }
                        out.println("              </tbody>");
                        out.println("            </table>");
                        out.println("            </div>");
                    } else if (qr.getTextAnswers().isEmpty()) {
                        out.println("            <p class=\"aira-meta\">No text responses.</p>");
                    } else {
                        out.println("            <ul>");
                        for (String text : qr.getTextAnswers()) {
                            out.println("              <li>" + escapeHtml(text) + "</li>");
                        }
                        out.println("            </ul>");
                    }
                }
            }
            out.println("            <p><a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, id)) + "\">Back to Assignment</a></p>");
            out.println("          </section>");
        });
    }
}
