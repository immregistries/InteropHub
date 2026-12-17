package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.parseIntOrNull;
import static org.airahub.interophub.servlet.AdminSpacePage.parseLong;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicMeetingPoll;
import org.airahub.interophub.model.EsTopicMeetingPollOption;
import org.airahub.interophub.model.EsTopicMeetingPollResponse.PollResponseValue;
import org.airahub.interophub.service.EsTopicMeetingPollService;
import org.airahub.interophub.service.PublicUrlService;

/**
 * Meeting polls inside a Topic Space: {@code /admin/spaces/{code}/polls} lists the polls of this space's meeting
 * series ({@code ?series=} narrows to one series) and creates one; {@code .../polls/{id}} edits a poll, its
 * proposed times, and shows its results. A poll from another space's series is not found here.
 */
final class AdminSpacePollPages implements AdminSpacePage.Handler {

    private static final DateTimeFormatter LOCAL_INPUT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final DateTimeFormatter DISPLAY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final EsTopicMeetingDao seriesDao = new EsTopicMeetingDao();
    private final EsTopicMeetingPollService pollService = new EsTopicMeetingPollService();
    private final PublicUrlService publicUrlService = new PublicUrlService();

    @Override
    public void get(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            renderList(page, parseLong(page.param("series")), page.param("message"));
            return;
        }
        EsTopicMeetingPoll poll = findPollInSpace(page, page.rest.get(0));
        if (poll == null) {
            page.notFound();
            return;
        }
        renderPoll(page, poll, page.param("message"));
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            handleCreate(page);
            return;
        }
        EsTopicMeetingPoll poll = findPollInSpace(page, page.rest.get(0));
        if (poll == null) {
            page.notFound();
            return;
        }
        Long pollId = poll.getEsTopicMeetingPollId();
        String action = page.param("action");
        String message = "Saved";
        try {
            if ("updatePoll".equals(action)) {
                pollService.updatePoll(pollId, page.param("pollName"), page.param("pollDescription"),
                        page.param("defaultTimezone"));
            } else if ("addOption".equals(action)) {
                String timezone = page.param("inputTimezone");
                pollService.addOption(pollId, parseLocalDateTime(page.param("startsAtLocal")),
                        parseLocalDateTime(page.param("endsAtLocal")),
                        timezone == null ? poll.getDefaultTimezone() : timezone);
            } else if ("updateOption".equals(action)) {
                pollService.updateOption(pollId, parseLong(page.param("optionId")),
                        parseIntOrNull(page.param("displayOrder")), parseLocalDateTime(page.param("startsAtLocal")),
                        parseLocalDateTime(page.param("endsAtLocal")), page.param("inputTimezone"));
            } else if ("deleteOption".equals(action)) {
                pollService.deleteOption(pollId, parseLong(page.param("optionId")));
            } else {
                message = null;
            }
        } catch (Exception ex) {
            message = ex.getMessage();
        }
        page.redirect(AdminSpacesServlet.Tab.POLLS, String.valueOf(pollId),
                message == null ? null : "message=" + urlEncode(message));
    }

    private void handleCreate(AdminSpacePage page) throws IOException {
        EsTopicMeeting series = AdminSpaceMeetingPages
                .findSeriesInSpace(page.spaceId(), parseLong(page.param("esTopicMeetingId"))).orElse(null);
        if (series == null) {
            page.redirect(AdminSpacesServlet.Tab.POLLS, null, "message=" + urlEncode("Choose a meeting series."));
            return;
        }
        try {
            EsTopicMeetingPoll created = pollService.createPoll(series.getEsTopicMeetingId(), page.param("pollName"),
                    page.param("pollDescription"), page.param("defaultTimezone"));
            page.redirect(AdminSpacesServlet.Tab.POLLS, String.valueOf(created.getEsTopicMeetingPollId()),
                    "message=" + urlEncode("Poll created"));
        } catch (Exception ex) {
            page.redirect(AdminSpacesServlet.Tab.POLLS, null,
                    "series=" + series.getEsTopicMeetingId() + "&message=" + urlEncode(ex.getMessage()));
        }
    }

    /** A poll, if it exists and its meeting series is in this space. */
    private EsTopicMeetingPoll findPollInSpace(AdminSpacePage page, String idPart) {
        Long pollId = parseLong(idPart);
        if (pollId == null) {
            return null;
        }
        EsTopicMeetingPoll poll;
        try {
            poll = pollService.getPollRequired(pollId);
        } catch (Exception ex) {
            return null;
        }
        return AdminSpaceMeetingPages.findSeriesInSpace(page.spaceId(), poll.getEsTopicMeetingId()).isPresent()
                ? poll
                : null;
    }

    // ---------------------------------------------------------------- pages

    private void renderList(AdminSpacePage page, Long seriesFilter, String message) throws IOException {
        List<EsTopicMeeting> allSeries = seriesDao.findBySpaceId(page.spaceId());
        EsTopicMeeting chosen = allSeries.stream()
                .filter(s -> s.getEsTopicMeetingId().equals(seriesFilter))
                .findFirst().orElse(null);
        List<EsTopicMeeting> shown = chosen == null ? allSeries : List.of(chosen);
        List<Row> rows = new ArrayList<>();
        for (EsTopicMeeting series : shown) {
            for (EsTopicMeetingPoll poll : pollService.listPollsForMeeting(series.getEsTopicMeetingId())) {
                rows.add(new Row(series, poll));
            }
        }
        List<EsTopicMeeting> activeSeries = allSeries.stream()
                .filter(s -> s.getStatus() == EsTopicMeeting.MeetingStatus.ACTIVE)
                .toList();
        String listHref = page.href(AdminSpacesServlet.Tab.POLLS);

        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Meeting Polls</h2>");
            out.println("            <p class=\"aira-meta\">Polls for choosing meeting times, for this Topic Space's"
                    + " meeting series.</p>");
            if (message != null) {
                out.println("            <div class=\"aira-alert aira-alert--info\"><p>" + escapeHtml(message)
                        + "</p></div>");
            }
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
            out.println("              <thead><tr><th>Poll Name</th><th>Meeting series</th><th>Timezone</th>"
                    + "<th>Public Link</th></tr></thead>");
            out.println("              <tbody>");
            for (Row row : rows) {
                String publicLink = publicUrlService.resolveExternalUrl(
                        "/es/meeting-poll?pollId=" + row.poll().getEsTopicMeetingPollId());
                out.println("                <tr>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.POLLS,
                                String.valueOf(row.poll().getEsTopicMeetingPollId())))
                        + "\">" + escapeHtml(orEmpty(row.poll().getPollName())) + "</a></td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS,
                                String.valueOf(row.series().getEsTopicMeetingId())))
                        + "\">" + escapeHtml(orEmpty(row.series().getMeetingName())) + "</a></td>");
                out.println("                  <td>" + escapeHtml(orEmpty(row.poll().getDefaultTimezone())) + "</td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\"" + escapeHtml(publicLink)
                        + "\">View</a></td>");
                out.println("                </tr>");
            }
            if (rows.isEmpty()) {
                out.println("                <tr><td colspan=\"4\">No polls yet.</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");

            out.println("            <h3 class=\"aira-subsection-title\">Create Poll</h3>");
            if (activeSeries.isEmpty()) {
                out.println("            <p class=\"aira-meta\">This Topic Space has no active meeting series. <a"
                        + " class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS, "new"))
                        + "\">Start a meeting series</a> first.</p>");
            } else {
                out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + escapeHtml(listHref) + "\">");
                out.println("              <div class=\"aira-field\">");
                out.println("                <label for=\"esTopicMeetingId\">Meeting series</label>");
                out.println("                <select class=\"aira-select\" id=\"esTopicMeetingId\" name=\"esTopicMeetingId\" required>");
                for (EsTopicMeeting series : activeSeries) {
                    out.println("                  <option value=\"" + series.getEsTopicMeetingId() + "\""
                            + (series == chosen ? " selected" : "") + ">"
                            + escapeHtml(orEmpty(series.getMeetingName())) + "</option>");
                }
                out.println("                </select>");
                out.println("              </div>");
                out.println("              <div class=\"aira-field\">");
                out.println("                <label for=\"pollName\">Poll Name</label>");
                out.println("                <input class=\"aira-input\" id=\"pollName\" type=\"text\" name=\"pollName\" maxlength=\"160\" required>");
                out.println("              </div>");
                out.println("              <div class=\"aira-field\">");
                out.println("                <label for=\"pollDescription\">Description</label>");
                out.println("                <textarea class=\"aira-textarea\" id=\"pollDescription\" name=\"pollDescription\" rows=\"3\"></textarea>");
                out.println("              </div>");
                printTimezoneSelect(out, "defaultTimezone", EsTopicMeetingPollService.DEFAULT_TIMEZONE);
                out.println("              <div class=\"aira-action-group\">");
                out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Create Poll</button>");
                out.println("              </div>");
                out.println("            </form>");
            }
            out.println("          </section>");
        });
    }

    private record Row(EsTopicMeeting series, EsTopicMeetingPoll poll) {
    }

    private void renderPoll(AdminSpacePage page, EsTopicMeetingPoll poll, String message) throws IOException {
        Long pollId = poll.getEsTopicMeetingPollId();
        List<EsTopicMeetingPollOption> options = pollService.listOptionsOrdered(pollId);
        EsTopicMeetingPollService.PollResultsData results = pollService.getResults(pollId);
        String publicUrl = publicUrlService.resolveExternalUrl("/es/meeting-poll?pollId=" + pollId);
        String pollHref = escapeHtml(page.href(AdminSpacesServlet.Tab.POLLS, String.valueOf(pollId)));
        EsTopicMeeting series = seriesDao.findById(poll.getEsTopicMeetingId()).orElse(null);

        page.render(orEmpty(poll.getPollName()), null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Edit Meeting Poll</h2>");
            if (series != null) {
                out.println("            <p><strong>Meeting series:</strong> <a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS,
                                String.valueOf(series.getEsTopicMeetingId())))
                        + "\">" + escapeHtml(orEmpty(series.getMeetingName())) + "</a></p>");
            }
            if (message != null) {
                out.println("            <div class=\"aira-alert aira-alert--info\"><p>" + escapeHtml(message)
                        + "</p></div>");
            }
            out.println("            <p><strong>Public Link:</strong> <a class=\"aira-inline-link\" href=\""
                    + escapeHtml(publicUrl) + "\">" + escapeHtml(publicUrl) + "</a></p>");

            out.println("            <h3 class=\"aira-subsection-title\">Poll Settings</h3>");
            out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + pollHref + "\">");
            out.println("              <input type=\"hidden\" name=\"action\" value=\"updatePoll\">");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"pollName\">Poll Name</label>");
            out.println("                <input class=\"aira-input\" id=\"pollName\" type=\"text\" name=\"pollName\" maxlength=\"160\" value=\""
                    + escapeHtml(orEmpty(poll.getPollName())) + "\" required>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"pollDescription\">Description</label>");
            out.println("                <textarea class=\"aira-textarea\" id=\"pollDescription\" name=\"pollDescription\" rows=\"3\">"
                    + escapeHtml(orEmpty(poll.getPollDescription())) + "</textarea>");
            out.println("              </div>");
            printTimezoneSelect(out, "defaultTimezone", poll.getDefaultTimezone());
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Save Poll</button>");
            out.println("              </div>");
            out.println("            </form>");

            out.println("            <h3 class=\"aira-subsection-title\">Proposed Times</h3>");
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Order</th><th>Start</th><th>End</th><th>Actions</th></tr></thead>");
            out.println("              <tbody>");
            for (EsTopicMeetingPollOption option : options) {
                LocalDateTime startLocal = pollService.fromUtcToLocal(option.getStartsAtUtc(), poll.getDefaultTimezone());
                LocalDateTime endLocal = option.getEndsAtUtc() == null ? null
                        : pollService.fromUtcToLocal(option.getEndsAtUtc(), poll.getDefaultTimezone());
                out.println("                <tr>");
                out.println("                  <td colspan=\"4\">");
                out.println("                    <form class=\"aira-form\" method=\"post\" action=\"" + pollHref + "\">");
                out.println("                      <input type=\"hidden\" name=\"action\" value=\"updateOption\">");
                out.println("                      <input type=\"hidden\" name=\"optionId\" value=\""
                        + option.getEsTopicMeetingPollOptionId() + "\">");
                out.println("                      <div class=\"aira-field-row\">");
                out.println("                        <div class=\"aira-field\">");
                out.println("                          <label>Order</label>");
                out.println("                          <input class=\"aira-input\" type=\"number\" name=\"displayOrder\" value=\""
                        + option.getDisplayOrder() + "\" required>");
                out.println("                        </div>");
                out.println("                        <div class=\"aira-field\">");
                out.println("                          <label>Start</label>");
                out.println("                          <input class=\"aira-input\" type=\"datetime-local\" name=\"startsAtLocal\" value=\""
                        + formatLocalForInput(startLocal) + "\" required>");
                out.println("                        </div>");
                out.println("                        <div class=\"aira-field\">");
                out.println("                          <label>End</label>");
                out.println("                          <input class=\"aira-input\" type=\"datetime-local\" name=\"endsAtLocal\" value=\""
                        + formatLocalForInput(endLocal) + "\">");
                out.println("                        </div>");
                out.println("                      </div>");
                out.println("                      <input type=\"hidden\" name=\"inputTimezone\" value=\""
                        + escapeHtml(poll.getDefaultTimezone()) + "\">");
                out.println("                      <div class=\"aira-action-group\">");
                out.println("                        <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\">Save Option</button>");
                out.println("                      </div>");
                out.println("                    </form>");
                out.println("                    <form method=\"post\" action=\"" + pollHref + "\">");
                out.println("                      <input type=\"hidden\" name=\"action\" value=\"deleteOption\">");
                out.println("                      <input type=\"hidden\" name=\"optionId\" value=\""
                        + option.getEsTopicMeetingPollOptionId() + "\">");
                out.println("                      <div class=\"aira-action-group\">");
                out.println("                        <button class=\"aira-button aira-button--danger aira-button--small\" type=\"submit\">Delete Option</button>");
                out.println("                      </div>");
                out.println("                    </form>");
                out.println("                  </td>");
                out.println("                </tr>");
            }
            if (options.isEmpty()) {
                out.println("                <tr><td colspan=\"4\">No options yet.</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");

            out.println("            <h3 class=\"aira-subsection-title\">Add Option</h3>");
            out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + pollHref + "\">");
            out.println("              <input type=\"hidden\" name=\"action\" value=\"addOption\">");
            out.println("              <input type=\"hidden\" name=\"inputTimezone\" value=\""
                    + escapeHtml(poll.getDefaultTimezone()) + "\">");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"startsAtLocal\">Start</label>");
            out.println("                <input class=\"aira-input\" id=\"startsAtLocal\" type=\"datetime-local\" name=\"startsAtLocal\" required>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"endsAtLocal\">End</label>");
            out.println("                <input class=\"aira-input\" id=\"endsAtLocal\" type=\"datetime-local\" name=\"endsAtLocal\">");
            out.println("              </div>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Add Option</button>");
            out.println("              </div>");
            out.println("            </form>");

            out.println("            <h3 class=\"aira-subsection-title\">Results</h3>");
            renderResultsTable(out, results, poll.getDefaultTimezone());
            out.println("            <p><a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.POLLS) + "?series=" + poll.getEsTopicMeetingId())
                    + "\">Back to Meeting Polls</a></p>");
            out.println("          </section>");
        });
    }

    private void renderResultsTable(PrintWriter out, EsTopicMeetingPollService.PollResultsData results,
            String defaultTimezone) {
        out.println("            <div class=\"aira-table-wrap\">");
        out.println("            <table class=\"aira-table\">");
        out.println("              <thead><tr><th>Proposed Time (" + escapeHtml(defaultTimezone)
                + ")</th><th>YES</th><th>MAYBE</th><th>NO</th></tr></thead>");
        out.println("              <tbody>");
        for (EsTopicMeetingPollOption option : results.options()) {
            LocalDateTime localStart = pollService.fromUtcToLocal(option.getStartsAtUtc(), defaultTimezone);
            LocalDateTime localEnd = option.getEndsAtUtc() == null ? null
                    : pollService.fromUtcToLocal(option.getEndsAtUtc(), defaultTimezone);
            Map<PollResponseValue, Integer> counts = results.countsByOption().get(option.getEsTopicMeetingPollOptionId());
            Map<PollResponseValue, List<String>> names = results.namesByOption()
                    .get(option.getEsTopicMeetingPollOptionId());
            out.println("                <tr>");
            out.println("                  <td>" + escapeHtml(formatDisplayRange(localStart, localEnd)) + "</td>");
            out.println("                  <td>" + renderCell(counts, names, PollResponseValue.YES) + "</td>");
            out.println("                  <td>" + renderCell(counts, names, PollResponseValue.MAYBE) + "</td>");
            out.println("                  <td>" + renderCell(counts, names, PollResponseValue.NO) + "</td>");
            out.println("                </tr>");
        }
        if (results.options().isEmpty()) {
            out.println("                <tr><td colspan=\"4\">No poll options found.</td></tr>");
        }
        out.println("              </tbody>");
        out.println("            </table>");
        out.println("            </div>");
    }

    private static void printTimezoneSelect(PrintWriter out, String name, String selectedTimezone) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">Default Timezone</label>");
        out.println("                <select class=\"aira-select\" id=\"" + name + "\" name=\"" + name + "\">");
        for (String timezone : EsTopicMeetingPollService.ALLOWED_TIMEZONES) {
            out.println("                  <option value=\"" + timezone + "\""
                    + (timezone.equals(selectedTimezone) ? " selected" : "") + ">" + timezone + "</option>");
        }
        out.println("                </select>");
        out.println("              </div>");
    }

    private static String renderCell(Map<PollResponseValue, Integer> counts, Map<PollResponseValue, List<String>> names,
            PollResponseValue key) {
        int count = counts != null && counts.get(key) != null ? counts.get(key) : 0;
        String namesText = "";
        if (names != null && names.get(key) != null && !names.get(key).isEmpty()) {
            namesText = "<br><small>" + escapeHtml(String.join(", ", names.get(key))) + "</small>";
        }
        return count + namesText;
    }

    private static String formatDisplayRange(LocalDateTime localStart, LocalDateTime localEnd) {
        if (localStart == null) {
            return "";
        }
        String start = DISPLAY_FORMAT.format(localStart);
        return localEnd == null ? start : start + " to " + DISPLAY_FORMAT.format(localEnd);
    }

    private static String formatLocalForInput(LocalDateTime value) {
        return value == null ? "" : LOCAL_INPUT_FORMAT.format(value);
    }

    private static LocalDateTime parseLocalDateTime(String value) {
        return value == null ? null : LocalDateTime.parse(value, LOCAL_INPUT_FORMAT);
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(orEmpty(value), StandardCharsets.UTF_8);
    }
}
