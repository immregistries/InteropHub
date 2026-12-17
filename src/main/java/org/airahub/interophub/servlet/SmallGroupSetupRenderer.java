package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.time.ZoneId;
import java.util.List;
import org.airahub.interophub.dao.SmallGroupQueries;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.service.ChecklistHints;
import org.airahub.interophub.service.MeetingCalendarFile;
import org.airahub.interophub.service.MeetingTimeFormatter;
import org.airahub.interophub.service.SmallGroupSetupRules;
import org.airahub.interophub.service.SmallGroupSetupService;
import org.airahub.interophub.service.ViewerTimeZones;

/**
 * The top of a Small Group page: the Getting ready steps, in order, each with
 * why it matters and the button that does it, and the Meetings section with the
 * series' Zoom link. Built from shared aira-* components only.
 */
final class SmallGroupSetupRenderer {

    private SmallGroupSetupRenderer() {
    }

    /** What the panel links to, gathered by the page. */
    record Links(String contextPath, String base, String participationUrl, ChecklistHints.Kickoff kickoff,
            SmallGroupQueries.GuideChoice guide) {
    }

    static void panel(PrintWriter out, SmallGroupSetupService.Setup setup, Links links, boolean canEdit) {
        List<SmallGroupSetupRules.Step> steps = setup.steps();
        int done = SmallGroupSetupRules.done(steps);
        out.println("      <section class=\"aira-section-card\" id=\"getting-ready\" aria-labelledby=\"getting-ready-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"getting-ready-title\">Getting ready</h2>");
        out.println("          <p class=\"aira-meta\">" + done + " of " + steps.size() + " done</p></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        out.println("          <p>Work down these steps in order. Each one says what it's for and has the button"
                + " that does it. The checklist further down has the rest of the Small Group's work.</p>");
        out.println("          <div class=\"aira-table-wrap\"><table class=\"aira-table\"><caption"
                + " class=\"aira-visually-hidden\">Getting ready steps</caption><thead><tr>");
        out.println("            <th scope=\"col\">Step</th><th scope=\"col\">Where it stands</th>"
                + "<th scope=\"col\"><span class=\"aira-visually-hidden\">Actions</span></th>");
        out.println("          </tr></thead><tbody>");
        for (SmallGroupSetupRules.Step step : steps) {
            out.println("            <tr id=\"step-" + step.key().name().toLowerCase(java.util.Locale.ROOT) + "\">");
            out.println("              <th scope=\"row\"><strong>" + step.number() + ". "
                    + InitiativeHtml.esc(step.title()) + "</strong>");
            out.println("                <p class=\"aira-meta\">" + InitiativeHtml.esc(step.why()) + "</p></th>");
            String status = step.state() == SmallGroupSetupRules.State.WAITING ? step.blockedBy() : step.status();
            out.println("              <td>" + badge(step.state()) + (status == null ? ""
                    : " " + InitiativeHtml.esc(status)) + "</td>");
            out.println("              <td>" + (canEdit ? action(step, links) : "") + "</td>");
            out.println("            </tr>");
        }
        out.println("          </tbody></table></div>");
        out.println("        </div>");
        out.println("      </section>");
    }

    private static String badge(SmallGroupSetupRules.State state) {
        return switch (state) {
            case DONE -> InitiativePageRenderer.badge("ACTIVE", "Done");
            case TODO -> InitiativePageRenderer.badge("TODO", "To do");
            case WAITING -> InitiativePageRenderer.badge("PLANNING", "Waiting");
        };
    }

    private static String action(SmallGroupSetupRules.Step step, Links links) {
        boolean waiting = step.state() == SmallGroupSetupRules.State.WAITING;
        boolean done = step.state() == SmallGroupSetupRules.State.DONE;
        String kind = done ? "aira-button--secondary" : "aira-button--primary";
        return switch (step.key()) {
            case DETAILS -> dialogButton("edit-details", done ? "Edit details" : "Set the details", kind);
            case GUIDE -> dialogButton("setup-guide", links.guide() == null ? "Choose the Topic Reference"
                    : done ? "Change" : "Set who can read it", kind)
                    + (links.guide() == null ? "" : " " + link(SmallGroupPageRenderer.guideHref(links.contextPath(),
                            links.guide()), "Open it", "aira-button--ghost"));
            case MEETINGS -> waiting ? disabled("Go to Meetings") : link("#meetings", "Go to Meetings", kind);
            case PARTICIPATION -> dialogButton("participation", done ? "Change" : "Open the participation page", kind)
                    + (links.participationUrl() == null ? ""
                            : " " + link(links.participationUrl(), "View it", "aira-button--ghost"));
            case INVITE -> waiting ? disabled("Invite people")
                    : link(links.base() + "/invite", done ? "Invite more people" : "Invite people", kind);
            case KICKOFF -> waiting || links.kickoff() == null || links.kickoff().setupPath() == null
                    ? disabled("Set up the kickoff round")
                    : link(links.contextPath() + links.kickoff().setupPath(),
                            links.kickoff().roundNumber() == null ? "Set up the kickoff round" : "Open the round",
                            kind);
            case ANSWERS -> waiting ? disabled("Coverage") : link(links.base() + "/coverage", "Coverage", kind);
        };
    }

    private static String dialogButton(String dialog, String label, String kind) {
        return "<button class=\"aira-button aira-button--small " + kind + "\" type=\"button\" data-dialog-open=\""
                + dialog + "\">" + InitiativeHtml.esc(label) + "</button>";
    }

    private static String link(String href, String label, String kind) {
        return "<a class=\"aira-button aira-button--small " + kind + "\" href=\"" + InitiativeHtml.esc(href) + "\">"
                + InitiativeHtml.esc(label) + "</a>";
    }

    private static String disabled(String label) {
        return "<button class=\"aira-button aira-button--small aira-button--secondary\" type=\"button\" disabled>"
                + InitiativeHtml.esc(label) + "</button>";
    }

    /** Choose the guide and who can read it, in one place. */
    static void guideDialog(PrintWriter out, EsSmallGroup group, List<SmallGroupQueries.GuideChoice> choices,
            SmallGroupQueries.GuideChoice linked, FormInput input) {
        String id = "setup-guide";
        String action = "setup-guide";
        InitiativePageRenderer.dialogStart(out, id, "Topic Reference", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Topic Reference</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"\">");
        InitiativePageRenderer.formError(out, input, action);
        out.println("          <input type=\"hidden\" name=\"action\" value=\"" + action + "\" />");
        out.println("          <p class=\"aira-meta\">The group's working document, registered on the group's topic."
                + " Group members and Reviewers read it and comment on it.</p>");
        String selected = input.value(action, "guideDocumentId",
                linked == null ? "" : String.valueOf(linked.guideDocumentId()));
        out.println("          <div class=\"aira-field\"><label for=\"setupGuideId\">Topic Reference</label>");
        out.println("            <select class=\"aira-select\" id=\"setupGuideId\" name=\"guideDocumentId\">");
        out.println("              <option value=\"\">None</option>");
        int offered = 0;
        for (SmallGroupQueries.GuideChoice guide : choices) {
            if (!guide.topicId().equals(group.getEsTopicId())) {
                continue;
            }
            offered++;
            String mark = String.valueOf(guide.guideDocumentId()).equals(selected) ? " selected" : "";
            out.println("              <option value=\"" + guide.guideDocumentId() + "\"" + mark + ">"
                    + InitiativeHtml.esc(guide.title()) + "</option>");
        }
        out.println("            </select>");
        out.println("            <p class=\"aira-field-help\">" + (offered == 0
                ? "The group's topic has no Topic Reference yet. Register one on the topic first."
                : "Only guides on the group's own topic are offered.") + "</p></div>");
        boolean groupOnly = "1".equals(input.value(action, "groupOnly",
                linked == null || linked.groupOnly() ? "1" : ""));
        out.println("          <label class=\"aira-check\" for=\"setupGroupOnly\"><input type=\"checkbox\""
                + " id=\"setupGroupOnly\" name=\"groupOnly\" value=\"1\"" + (groupOnly ? " checked" : "")
                + "> <span>Only this Small Group can read it (work group only)</span></label>");
        out.println("          <p class=\"aira-field-help\">Readers are then the group's Group members and Reviewers,"
                + " the initiative's managers, the topic's editors and admins. Others on the topic see that it"
                + " exists, with a link to the participation page.</p>");
        InitiativePageRenderer.dialogActions(out, id, "Save");
        out.println("        </form></dialog>");
    }

    static void meetings(PrintWriter out, SmallGroupSetupService.Setup setup, EsSmallGroup group, String contextPath,
            ZoneId viewerZone, boolean canEdit, boolean admin, FormInput input) {
        EsTopicMeeting series = setup.series();
        List<SmallGroupSetupService.MeetingRow> rows = setup.meetings();
        out.println("      <section class=\"aira-table-panel\" id=\"meetings\"><div class=\"aira-table-panel__header\"><div>");
        out.println("        <h2 class=\"aira-table-panel__title\">Meetings</h2>");
        if (series == null) {
            out.println("        <p class=\"aira-table-panel__description\">Choose the group's meeting series in Group"
                    + " details to see its meetings here.</p></div></div></section>");
            return;
        }
        out.println("        <p class=\"aira-table-panel__description\">The meetings of <strong>"
                + InitiativeHtml.esc(series.getMeetingName()) + "</strong> in the cycle. Group members are asked which"
                + " ones they can attend. Those who ask for calendar invites get one, with the Zoom link, for each meeting"
                + " they can attend.</p>");
        String seriesUrl = series.getOnlineMeetingUrl() == null || series.getOnlineMeetingUrl().isBlank() ? null
                : series.getOnlineMeetingUrl().trim();
        out.println("        <p class=\"aira-table-panel__description\">Zoom link: " + (seriesUrl == null
                ? InitiativePageRenderer.badge("TODO", "Not set") + " Create the meeting in Zoom, then add its link with"
                        + " the Zoom link button, before you invite people."
                : "<a class=\"aira-inline-link\" href=\"" + InitiativeHtml.esc(seriesUrl) + "\">"
                        + InitiativeHtml.esc(seriesUrl) + "</a>") + "</p>");
        String note;
        if (group.getCycleStartDate() == null || group.getCloseoutDate() == null) {
            note = "Set the cycle start and closeout dates in Group details to see the cycle's meetings here.";
        } else if (rows.isEmpty()) {
            note = "No meetings in the cycle yet." + (admin ? " Add them with Add a meeting." : " An InteropHub admin"
                    + " adds them.");
        } else {
            note = "To move, rename or cancel a meeting, or give one meeting a different Zoom link, open it. Everyone"
                    + " holding its calendar invite gets an update by email."
                    + (admin ? "" : " Only an InteropHub admin can add meetings or change the Zoom link.");
        }
        out.println("        <p class=\"aira-table-panel__description\">" + InitiativeHtml.esc(note) + "</p>");
        out.println("      </div>");
        out.println("        <div class=\"aira-table-panel__actions\">");
        if (canEdit && admin) {
            out.println("          <button class=\"aira-button aira-button--small aira-button--secondary\""
                    + " type=\"button\" data-dialog-open=\"setup-join\">Zoom link</button>");
            out.println("          <button class=\"aira-button aira-button--small aira-button--secondary\""
                    + " type=\"button\" data-dialog-open=\"setup-add-meeting\">Add a meeting</button>");
        }
        out.println("          <a class=\"aira-button aira-button--small aira-button--ghost\" href=\""
                + InitiativeHtml.esc(contextPath + "/es/meeting-series?seriesId=" + series.getEsTopicMeetingId())
                + "\">Series page</a>");
        out.println("        </div>");
        out.println("      </div>");
        if (!rows.isEmpty()) {
            out.println("        <div class=\"aira-table-wrap\"><table class=\"aira-table\"><caption"
                    + " class=\"aira-visually-hidden\">Meetings in the cycle</caption><thead><tr>");
            out.println("          <th scope=\"col\">When</th><th scope=\"col\">Meeting</th><th scope=\"col\">Status</th>"
                    + "<th scope=\"col\">Zoom link</th><th scope=\"col\">Calendar invites</th>");
            out.println("        </tr></thead><tbody>");
            for (SmallGroupSetupService.MeetingRow row : rows) {
                EsMeeting meeting = row.meeting();
                String href = contextPath + "/es/agenda?meetingId=" + meeting.getEsMeetingId();
                out.println("          <tr><td>" + InitiativeHtml.esc(MeetingTimeFormatter.forViewer(
                        meeting.getScheduledStart(), meeting.getScheduledEnd(), meeting.getTimezoneId(), viewerZone))
                        + "</td>");
                out.println("            <th scope=\"row\"><a class=\"aira-inline-link\" href=\"" + InitiativeHtml.esc(href)
                        + "\">" + InitiativeHtml.esc(meeting.getMeetingName()) + "</a></th>");
                out.println("            <td>" + InitiativeHtml.esc(statusLabel(meeting.getStatus())) + "</td>");
                out.println("            <td>" + (MeetingCalendarFile.joinUrl(meeting) == null
                        ? InitiativePageRenderer.badge("TODO", "Missing") : "Set") + "</td>");
                out.println("            <td>" + (meeting.isCalendarManagedByInteropHub()
                        ? "From InteropHub" + (row.invitesSent() > 0 ? ", " + row.invitesSent() + " sent" : ", none sent yet")
                        : InitiativePageRenderer.badge("TODO", "Outside InteropHub")) + "</td></tr>");
            }
            out.println("        </tbody></table></div>");
        }
        out.println("      </section>");
        if (canEdit && admin) {
            joinDialog(out, setup, series, input);
            addMeetingDialog(out, setup, series, input);
        }
    }

    private static void joinDialog(PrintWriter out, SmallGroupSetupService.Setup setup, EsTopicMeeting series,
            FormInput input) {
        String id = "setup-join";
        String action = "setup-join";
        InitiativePageRenderer.dialogStart(out, id, "Zoom link", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Zoom link</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"\">");
        InitiativePageRenderer.formError(out, input, action);
        out.println("          <input type=\"hidden\" name=\"action\" value=\"" + action + "\" />");
        out.println("          <p class=\"aira-meta\">Create the meeting in Zoom first, then paste its link here. It goes"
                + " in every calendar invite, so people join straight from their calendar.</p>");
        out.println("          <div class=\"aira-field\"><label for=\"setupJoinUrl\">Zoom link</label>");
        out.println("            <input class=\"aira-input\" type=\"url\" id=\"setupJoinUrl\" name=\"joinUrl\""
                + " maxlength=\"1000\" placeholder=\"https://us02web.zoom.us/j/...\" value=\""
                + InitiativeHtml.esc(input.value(action, "joinUrl", orEmpty(series.getOnlineMeetingUrl())))
                + "\" /></div>");
        out.println("          <div class=\"aira-field\"><label for=\"setupJoinDetails\">Join details (optional)</label>");
        out.println("            <textarea class=\"aira-input\" id=\"setupJoinDetails\" name=\"joinDetails\" rows=\"5\">"
                + InitiativeHtml.esc(input.value(action, "joinDetails", orEmpty(series.getOnlineMeetingDetails())))
                + "</textarea>");
        out.println("            <p class=\"aira-field-help\">Meeting ID, passcode and dial-in numbers, from Zoom's"
                + " invitation text. They go in the calendar invite under the link.</p></div>");
        int count = setup.upcomingWithoutOwnLink();
        out.println("          <label class=\"aira-check\" for=\"setupJoinApply\"><input type=\"checkbox\""
                + " id=\"setupJoinApply\" name=\"applyToUpcoming\" value=\"1\" checked> <span>Also use it for the"
                + " series' upcoming meetings (" + count + (count == 1 ? " meeting" : " meetings")
                + ")</span></label>");
        out.println("          <p class=\"aira-field-help\">Upcoming meetings that already have a different link of"
                + " their own keep it. Calendar invites already sent are updated by email.</p>");
        InitiativePageRenderer.dialogActions(out, id, "Save the Zoom link");
        out.println("        </form></dialog>");
    }

    private static void addMeetingDialog(PrintWriter out, SmallGroupSetupService.Setup setup, EsTopicMeeting series,
            FormInput input) {
        String id = "setup-add-meeting";
        String action = "setup-add-meeting";
        InitiativePageRenderer.dialogStart(out, id, "Add a meeting", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Add a meeting</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"\">");
        InitiativePageRenderer.formError(out, input, action);
        out.println("          <input type=\"hidden\" name=\"action\" value=\"" + action + "\" />");
        out.println("          <p class=\"aira-meta\">Adds a draft meeting to " + InitiativeHtml.esc(series.getMeetingName())
                + ", with the series' Zoom link. Group members are asked whether they can attend it, by an Action"
                + " needed item and a line in the next group email.</p>");
        out.println("          <div class=\"aira-field\"><label for=\"setupMeetingName\">Name</label>");
        out.println("            <input class=\"aira-input\" type=\"text\" id=\"setupMeetingName\" name=\"meetingName\""
                + " maxlength=\"200\" value=\"" + InitiativeHtml.esc(input.value(action, "meetingName",
                        series.getMeetingName())) + "\" /></div>");
        out.println("          <div class=\"aira-field\"><label for=\"setupMeetingDate\">Date</label>");
        out.println("            <input class=\"aira-input\" type=\"date\" id=\"setupMeetingDate\" name=\"meetingDate\""
                + " required value=\"" + InitiativeHtml.esc(input.value(action, "meetingDate", "")) + "\" /></div>");
        out.println("          <div class=\"aira-field\"><label for=\"setupMeetingStart\">Starts</label>");
        out.println("            <input class=\"aira-input\" type=\"time\" id=\"setupMeetingStart\" name=\"meetingStart\""
                + " required value=\"" + InitiativeHtml.esc(input.value(action, "meetingStart", "13:00")) + "\" /></div>");
        out.println("          <div class=\"aira-field\"><label for=\"setupMeetingEnd\">Ends</label>");
        out.println("            <input class=\"aira-input\" type=\"time\" id=\"setupMeetingEnd\" name=\"meetingEnd\""
                + " value=\"" + InitiativeHtml.esc(input.value(action, "meetingEnd", "14:00")) + "\" />");
        out.println("            <p class=\"aira-field-help\">In " + InitiativeHtml.esc(ViewerTimeZones.label(setup.zoneId()))
                + ", the series' time zone.</p></div>");
        InitiativePageRenderer.dialogActions(out, id, "Add the meeting");
        out.println("        </form></dialog>");
    }

    static String statusLabel(EsMeeting.MeetingStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case DRAFT -> "Draft";
            case PROPOSED -> "Proposed";
            case FINALIZED -> "Final agenda";
            case IN_SESSION -> "In session";
            case COMPLETED -> "Held";
            case CLOSED -> "Closed";
            case CANCELLED -> "Cancelled";
        };
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
