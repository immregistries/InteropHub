package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.time.ZoneId;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import org.airahub.interophub.service.ViewerTimeZones;
import java.util.Map;
import java.util.Set;
import org.airahub.interophub.dao.SmallGroupQueries;
import org.airahub.interophub.model.EsChecklist;
import org.airahub.interophub.model.EsChecklistItem;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeManager;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsInitiativeTimelineEntry;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupCampaign;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.ChecklistDueDates;
import org.airahub.interophub.service.ChecklistHints;
import org.airahub.interophub.service.PeopleToBringIn;
import org.airahub.interophub.service.ReviewTimes;
import org.airahub.interophub.service.SmallGroupCampaignService;
import org.airahub.interophub.service.SmallGroupParticipantRules;
import org.airahub.interophub.service.SmallGroupParticipationRules;
import org.airahub.interophub.service.SmallGroupSeriesComparison;

final class SmallGroupPageRenderer {

    private static final String[][] PRODUCT_AREAS = {
            {"GUIDANCE", "Guidance"},
            {"TESTS", "Tests"},
            {"SOFTWARE", "Software"}
    };

    /**
     * {@code meetings}: the person's step 2 totals (null without an account or meetings);
     * {@code hasMeetings}: the group has meetings in its cycle.
     */
    record ParticipantRow(EsSmallGroupParticipant participant, EsInitiativeMember member,
            org.airahub.interophub.service.SmallGroupMeetingRules.Summary meetings, boolean hasMeetings,
            String invites) {

        ParticipantRow(EsSmallGroupParticipant participant, EsInitiativeMember member,
                org.airahub.interophub.service.SmallGroupMeetingRules.Summary meetings, boolean hasMeetings) {
            this(participant, member, meetings, hasMeetings, null);
        }

        ParticipantRow(EsSmallGroupParticipant participant, EsInitiativeMember member) {
            this(participant, member, null, false);
        }
    }

    private SmallGroupPageRenderer() {
    }

    static void list(PrintWriter out, String contextPath, EsInitiative initiative, List<EsSmallGroup> groups,
            Map<Long, String> topicNames, Map<Long, Integer> participantCounts, List<EsTopic> topics,
            List<EsTopicMeeting> seriesChoices, List<EsSmallGroup> copySources, boolean canEdit, FormInput input) {
        String base = contextPath + "/es/initiatives/" + initiative.getInitiativeCode() + "/small-groups";
        out.println("      <div class=\"aira-page-header\"><div>");
        out.println("        <h1 class=\"aira-page-title\">Small Groups</h1>");
        out.println("      </div>");
        if (canEdit) {
            out.println("        <button class=\"aira-button aira-button--primary\" type=\"button\" data-dialog-open=\"new-small-group\">New Small Group</button>");
        }
        out.println("      </div>");
        if (groups.isEmpty()) {
            out.println("      <div class=\"aira-empty-state\"><p class=\"aira-empty-state__title\">No Small Groups yet.</p></div>");
        } else {
            out.println("      <div class=\"aira-table-wrap\"><table class=\"aira-table\"><thead><tr>");
            out.println("        <th scope=\"col\">Name</th><th scope=\"col\">Topic</th><th scope=\"col\">Status</th>");
            out.println("        <th scope=\"col\">Cycle</th><th scope=\"col\">Participants</th>");
            out.println("      </tr></thead><tbody>");
            for (EsSmallGroup group : groups) {
                String href = base + "/" + group.getEsSmallGroupId();
                out.println("        <tr>");
                out.println("          <th scope=\"row\"><a href=\"" + InitiativeHtml.esc(href) + "\">"
                        + InitiativeHtml.esc(group.getSmallGroupName()) + "</a></th>");
                out.println("          <td>" + InitiativeHtml.esc(topicNames.getOrDefault(group.getEsTopicId(), "")) + "</td>");
                out.println("          <td>" + InitiativePageRenderer.badge(group.getStatus().name(), group.getStatus().getLabel())
                        + "</td>");
                out.println("          <td>" + InitiativeHtml.esc(cycle(group)) + "</td>");
                out.println("          <td>" + participantCounts.getOrDefault(group.getEsSmallGroupId(), 0) + "</td>");
                out.println("        </tr>");
            }
            out.println("      </tbody></table></div>");
        }
        if (canEdit) {
            newDialog(out, contextPath, base, initiative, topics, seriesChoices, copySources, input);
        }
    }

    static void page(PrintWriter out, String contextPath, String base, EsInitiative initiative, EsSmallGroup group,
            EsTopic topic, List<EsTopic> topics, List<EsTopicMeeting> seriesChoices,
            List<SmallGroupQueries.GuideChoice> guideChoices, SmallGroupQueries.GuideChoice linkedGuide,
            List<ParticipantRow> participants,
            Map<Long, User> users, Map<Long, String> organizationNames, Set<Long> registeredIds, Set<Long> followingIds,
            PeopleToBringIn.Page bringIn, String bringFilter, String registrationUrl, List<EsSmallGroup> earlierGroups,
            boolean canEdit, ChecklistDueDates.Anchors anchors, EsChecklist checklist,
            List<EsChecklistItem> items, List<EsInitiativeManager> managers, Map<Long, String> userNames,
            Map<Long, List<EsInitiativeTimelineEntry>> itemTimeline, List<EsInitiativeTimelineEntry> checklistTimeline,
            List<EsInitiativeTimelineEntry> groupTimeline, User viewer, ChecklistHints.Facts facts,
            boolean upgradeAvailable, int availableVersion, boolean showRemoved, boolean hideDone, boolean templateAdmin,
            String participationUrl, List<SmallGroupCampaignService.Summary> campaigns, FormInput input,
            HttpServletRequest request, ViewerTimeZones.Choice timeZone,
            org.airahub.interophub.service.SmallGroupSetupService.Setup setup, boolean admin) {
        header(out, contextPath, base, group, topic, topics, seriesChoices, guideChoices, linkedGuide, canEdit, input);
        TimeZoneLine.write(out, request, timeZone, viewer != null);
        ChecklistHints.Kickoff kickoff = facts == null || facts.group() == null ? null : facts.group().kickoff();
        SmallGroupSetupRenderer.panel(out, setup, new SmallGroupSetupRenderer.Links(contextPath, base,
                participationUrl, kickoff, linkedGuide), canEdit);
        if (canEdit) {
            SmallGroupSetupRenderer.guideDialog(out, group, guideChoices, linkedGuide, input);
        }
        SmallGroupSetupRenderer.meetings(out, setup, group, contextPath, timeZone.zone(), canEdit, admin, input);
        participation(out, base, group, participationUrl, campaigns, timeZone.zone(), canEdit, input);
        participants(out, contextPath, base, initiative, participants, users, organizationNames, registeredIds,
                followingIds, registrationUrl, earlierGroups, canEdit, input);
        bringIn(out, base, initiative, bringIn, bringFilter, canEdit);
        ChecklistPageRenderer.Progress progress = ChecklistPageRenderer.progress(items, anchors,
                java.time.LocalDate.now());
        boolean openChecklist = showRemoved || hideDone || checklist == null;
        out.println("      <details class=\"aira-section-card\" id=\"checklist\"" + (openChecklist ? " open" : "")
                + " data-remember-open=\"small-group-checklist-" + group.getEsSmallGroupId() + "\">");
        out.println("        <summary class=\"aira-section-card__header\"><strong>Checklist</strong> <span"
                + " class=\"aira-meta\">" + InitiativeHtml.esc(progress.done() + " of " + progress.total() + " done"
                + (progress.overdue() > 0 ? " · " + progress.overdue() + " overdue" : ""))
                + ". The full list of a Small Group's work, from charter to closeout. Click to show or hide it."
                + "</span></summary>");
        out.println("        <div class=\"aira-section-card__body\">");
        ChecklistPageRenderer.embedded(out, contextPath, base, anchors, checklist, items, managers, userNames,
                itemTimeline, checklistTimeline, viewer, facts, canEdit, upgradeAvailable, availableVersion, showRemoved,
                hideDone, templateAdmin, input);
        out.println("        </div>");
        out.println("      </details>");
        out.println("      <script>(function () {");
        out.println("        var d = document.getElementById('checklist'); if (!d) { return; }");
        out.println("        var key = d.getAttribute('data-remember-open');");
        out.println("        try { if (sessionStorage.getItem(key) === '1' || /^#item-/.test(location.hash)) { d.open = true; }");
        out.println("          d.addEventListener('toggle', function () { sessionStorage.setItem(key, d.open ? '1' : '0'); });");
        out.println("        } catch (e) { }");
        out.println("      })();</script>");
        out.println("      <section class=\"aira-stack aira-stack--compact\">");
        out.println("        <h2>Small Group history</h2>");
        InitiativePageRenderer.timeline(out, base, groupTimeline, userNames, viewer, canEdit,
                EsInitiativeTimelineEntry.SubjectType.SMALL_GROUP, group.getEsSmallGroupId(), input);
        out.println("      </section>");
    }

    static void upgrade(PrintWriter out, String base, int fromVersion,
            org.airahub.interophub.model.EsChecklistTemplate next,
            org.airahub.interophub.service.ChecklistMerge.Result result, boolean canApply) {
        ChecklistPageRenderer.upgrade(out, base, fromVersion, next, result, canApply,
                "Closed and cancelled Small Groups keep the template they ran with.", "Back to the Small Group");
    }

    private static void header(PrintWriter out, String contextPath, String base, EsSmallGroup group, EsTopic topic,
            List<EsTopic> topics, List<EsTopicMeeting> seriesChoices, List<SmallGroupQueries.GuideChoice> guideChoices,
            SmallGroupQueries.GuideChoice linkedGuide, boolean canEdit, FormInput input) {
        EsTopicMeeting series = selected(seriesChoices, group.getEsTopicMeetingId());
        out.println("      <div class=\"aira-page-header\"><div>");
        out.println("        <h1 class=\"aira-page-title\">" + InitiativeHtml.esc(group.getSmallGroupName()) + "</h1>");
        out.println("        <p><strong>" + InitiativeHtml.esc(group.getSmallGroupName()) + "</strong> · "
                + InitiativeHtml.esc(group.getStatus().getLabel()));
        if (topic != null) {
            out.println("          · Topic: <a href=\"" + InitiativeHtml.esc(contextPath + "/es/topic/" + topic.getEsTopicId())
                    + "\">" + InitiativeHtml.esc(topic.getTopicName()) + "</a>");
        }
        if (series != null) {
            out.println("          · Series: <a href=\"" + InitiativeHtml.esc(contextPath + "/es/meeting-series?seriesId="
                    + series.getEsTopicMeetingId()) + "\">" + InitiativeHtml.esc(series.getMeetingName()) + "</a>");
        }
        out.println("        </p>");
        out.println("        <p>" + InitiativeHtml.esc(summaryLine(group)));
        if (linkedGuide != null) {
            out.println("          · Topic Reference: <a href=\"" + InitiativeHtml.esc(guideHref(contextPath, linkedGuide))
                    + "\">" + InitiativeHtml.esc(linkedGuide.title()) + "</a>"
                    + (linkedGuide.groupOnly() ? " (work group only)" : " (anyone who can see the topic)"));
        }
        if (group.getCharterUrl() != null && !group.getCharterUrl().isBlank()) {
            out.println("          · <a href=\"" + InitiativeHtml.esc(group.getCharterUrl()) + "\">Charter</a>");
        }
        out.println("        </p>");
        if (group.getBreakNote() != null && !group.getBreakNote().isBlank()) {
            out.println("        <p>" + InitiativeHtml.esc(group.getBreakNote()) + "</p>");
        }
        if (group.getDescription() != null && !group.getDescription().isBlank()) {
            out.println("        <p>" + InitiativeHtml.esc(group.getDescription()) + "</p>");
        }
        out.println("      </div>");
        if (canEdit) {
            out.println("        <div class=\"aira-cluster\">");
            out.println("          <button class=\"aira-button aira-button--secondary\" type=\"button\" data-dialog-open=\"edit-details\">Edit details</button>");
            out.println("          <button class=\"aira-button aira-button--secondary\" type=\"button\" data-dialog-open=\"group-status\">Change status</button>");
            out.println("        </div>");
        }
        out.println("      </div>");
        if (canEdit) {
            detailsDialog(out, base, group, topics, seriesChoices, guideChoices, input);
            statusDialog(out, group, input);
        }
    }

    private static void detailsDialog(PrintWriter out, String base, EsSmallGroup group, List<EsTopic> topics,
            List<EsTopicMeeting> seriesChoices, List<SmallGroupQueries.GuideChoice> guideChoices, FormInput input) {
        String id = "edit-details";
        InitiativePageRenderer.dialogStart(out, id, "Edit details", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Edit details</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"" + InitiativeHtml.esc(base)
                + "\" data-series-form data-context=\"" + InitiativeHtml.esc(contextOf(base)) + "\">");
        out.println("          <input type=\"hidden\" name=\"action\" value=\"save-small-group\" />");
        InitiativePageRenderer.formError(out, input, "save-small-group");
        textField(out, "groupName", "name", "Name", input.value("save-small-group", "name", group.getSmallGroupName()), 200, true);
        topicSelect(out, "groupTopicId", "topicId", topics, input.value("save-small-group", "topicId", String.valueOf(group.getEsTopicId())));
        seriesSelect(out, "groupSeriesId", seriesChoices, input.value("save-small-group", "seriesId",
                group.getEsTopicMeetingId() == null ? "" : String.valueOf(group.getEsTopicMeetingId())));
        out.println("          <p class=\"aira-meta\" data-series-empty hidden>This topic has no meeting series. <a data-series-create href=\"#\">Create a series</a> for the topic, then choose it here.</p>");
        dateRow(out, "groupCycleStart", "cycleStartDate", "Cycle start", input.value("save-small-group", "cycleStartDate", iso(group.getCycleStartDate())),
                "groupWorkingDay", "workingDayDate", "Working day", input.value("save-small-group", "workingDayDate", iso(group.getWorkingDayDate())),
                "groupCloseout", "closeoutDate", "Closeout", input.value("save-small-group", "closeoutDate", iso(group.getCloseoutDate())));
        areas(out, "save-small-group", group.getPrimaryProductAreas(), input);
        guideSelect(out, "groupGuideId", guideChoices, input.value("save-small-group", "guideDocumentId",
                group.getGuideDocumentId() == null ? "" : String.valueOf(group.getGuideDocumentId())));
        textField(out, "groupCharter", "charterUrl", "Charter URL", input.value("save-small-group", "charterUrl", group.getCharterUrl()), 2048, false);
        areaField(out, "groupBreak", "breakNote", "Break", input.value("save-small-group", "breakNote", group.getBreakNote()));
        areaField(out, "groupDescription", "description", "Description", input.value("save-small-group", "description", group.getDescription()));
        InitiativePageRenderer.dialogActions(out, id, "Save details");
        out.println("        </form></dialog>");
    }

    private static void participants(PrintWriter out, String contextPath, String base, EsInitiative initiative,
            List<ParticipantRow> participants, Map<Long, User> users, Map<Long, String> organizationNames,
            Set<Long> registeredIds, Set<Long> followingIds, String registrationUrl, List<EsSmallGroup> earlierGroups,
            boolean canEdit, FormInput input) {
        String peopleUrl = contextPath + "/es/initiatives/" + initiative.getInitiativeCode() + "/people/";
        out.println("      <section class=\"aira-table-panel\"><div class=\"aira-table-panel__header\">");
        out.println("        <h2 class=\"aira-table-panel__title\">Participants</h2>");
        if (canEdit) {
            out.println("        <div class=\"aira-table-panel__actions\">");
            out.println("          <button class=\"aira-button aira-button--small aira-button--secondary\" type=\"button\" data-dialog-open=\"add-participant\">Add participant</button>");
            if (!earlierGroups.isEmpty()) {
                out.println("          <button class=\"aira-button aira-button--small aira-button--ghost\" type=\"button\" data-dialog-open=\"copy-participants\">Copy participants</button>");
            }
            if (registrationUrl != null) {
                out.println("          <button class=\"aira-button aira-button--small aira-button--ghost\" type=\"button\" data-copy-value=\""
                        + attr(registrationUrl) + "\">Copy registration link for everyone not registered</button>");
            }
            out.println("        </div>");
        }
        out.println("      </div>");
        if (participants.isEmpty()) {
            out.println("        <p class=\"aira-meta\">No participants yet. People are added here directly. They do not need to sign in.</p>");
        } else {
            List<ParticipantRow> groupRows = new java.util.ArrayList<>();
            List<ParticipantRow> reviewerRows = new java.util.ArrayList<>();
            for (ParticipantRow row : participants) {
                if (SmallGroupParticipantRules.levelOf(row.participant().getParticipationLevel())
                        == EsSmallGroupParticipant.Level.REVIEWER) {
                    reviewerRows.add(row);
                } else {
                    groupRows.add(row);
                }
            }
            out.println("        <p class=\"aira-meta\">" + groupRows.size() + " in the Group, " + reviewerRows.size()
                    + (reviewerRows.size() == 1 ? " Reviewer" : " Reviewers")
                    + ". Group members attend the meetings and take on assignments. Reviewers review what the group produces.</p>");
            boolean meetingsColumn = false;
            for (ParticipantRow row : groupRows) {
                meetingsColumn |= row.hasMeetings();
            }
            participantTable(out, base, "Group", groupRows, peopleUrl, users, organizationNames, registeredIds,
                    followingIds, registrationUrl, canEdit, meetingsColumn);
            participantTable(out, base, "Reviewers", reviewerRows, peopleUrl, users, organizationNames, registeredIds,
                    followingIds, registrationUrl, canEdit, false);
        }
        out.println("      </section>");
        if (canEdit) {
            addDialog(out, contextPath, base, initiative, input);
            if (!earlierGroups.isEmpty()) {
                copyDialog(out, base, earlierGroups);
            }
            removeDialog(out, base, input);
        }
    }

    private static void participantTable(PrintWriter out, String base, String heading, List<ParticipantRow> rows,
            String peopleUrl, Map<Long, User> users, Map<Long, String> organizationNames, Set<Long> registeredIds,
            Set<Long> followingIds, String registrationUrl, boolean canEdit, boolean meetingsColumn) {
        out.println("        <h3>" + InitiativeHtml.esc(heading) + " (" + rows.size() + ")</h3>");
        if (rows.isEmpty()) {
            out.println("        <p class=\"aira-meta\">None yet.</p>");
            return;
        }
        out.println("        <div class=\"aira-table-wrap\"><table class=\"aira-table aira-table--compact\"><thead><tr>");
        out.println("          <th scope=\"col\">Name</th><th scope=\"col\">Organization</th><th scope=\"col\">Email</th>");
        out.println("          <th scope=\"col\">Level</th><th scope=\"col\">Role or team</th><th scope=\"col\">Registered</th><th scope=\"col\">Follows topic</th>"
                + (meetingsColumn ? "<th scope=\"col\">Meetings</th>" : ""));
        if (canEdit) {
            out.println("          <th scope=\"col\"><span class=\"aira-visually-hidden\">Remove</span></th>");
        }
        out.println("        </tr></thead><tbody>");
        for (ParticipantRow row : rows) {
            EsInitiativeMember member = row.member();
            String name = InitiativePageRenderer.personLabel(member, users);
            Long memberId = member == null ? null : member.getEsInitiativeMemberId();
            boolean registered = memberId != null && registeredIds != null && registeredIds.contains(memberId);
            String email = member == null ? "" : member.getEmail();
            String organization = member == null || organizationNames == null ? ""
                    : organizationNames.getOrDefault(member.getEsInitiativeOrganizationId(), "");
            out.println("          <tr><th scope=\"row\" class=\"aira-table__cell--primary\">");
            if (memberId != null) {
                out.println("            <a href=\"" + InitiativeHtml.esc(peopleUrl + memberId) + "\">"
                        + InitiativeHtml.esc(name) + "</a>");
            } else {
                out.println("            " + InitiativeHtml.esc(name));
            }
            out.println("          </th>");
            out.println("            <td>" + InitiativeHtml.esc(organization) + "</td>");
            out.println("            <td>" + InitiativeHtml.esc(email) + "</td><td>");
            EsSmallGroupParticipant.Level level = SmallGroupParticipantRules.levelOf(
                    row.participant().getParticipationLevel());
            if (canEdit) {
                out.println("              <form method=\"post\" action=\"" + InitiativeHtml.esc(base) + "\">");
                out.println("                <input type=\"hidden\" name=\"action\" value=\"update-level\" />");
                out.println("                <input type=\"hidden\" name=\"participantId\" value=\""
                        + row.participant().getEsSmallGroupParticipantId() + "\" />");
                out.println("                <select class=\"aira-select\" name=\"level\" data-submit-on-change"
                        + " aria-label=\"Level of " + InitiativeHtml.esc(name) + "\">");
                for (EsSmallGroupParticipant.Level option : EsSmallGroupParticipant.Level.values()) {
                    out.println("                  <option value=\"" + option.name() + "\""
                            + (option == level ? " selected" : "") + ">" + InitiativeHtml.esc(option.getLabel())
                            + "</option>");
                }
                out.println("                </select>");
                out.println("              </form>");
            } else {
                out.println("              " + InitiativeHtml.esc(level.getLabel()));
            }
            out.println("            </td><td>");
            String role = row.participant().getParticipantRole();
            if (canEdit) {
                out.println("              <form method=\"post\" action=\"" + InitiativeHtml.esc(base) + "\" data-inline-role>");
                out.println("                <input type=\"hidden\" name=\"action\" value=\"update-role\" />");
                out.println("                <input type=\"hidden\" name=\"participantId\" value=\""
                        + row.participant().getEsSmallGroupParticipantId() + "\" />");
                out.println("                <button class=\"initiative-checklist-text\" type=\"button\" data-inline-display>"
                        + InitiativeHtml.esc(role == null || role.isBlank() ? "Add role" : role) + "</button>");
                out.println("                <input class=\"aira-input\" name=\"role\" type=\"text\" maxlength=\"200\" hidden value=\""
                        + InitiativeHtml.esc(role) + "\" />");
                out.println("              </form>");
            } else {
                out.println("              " + InitiativeHtml.esc(role));
            }
            out.println("            </td>");
            out.println("            <td>" + (registered ? "✓" : "—"));
            if (!registered && canEdit && registrationUrl != null) {
                out.println("              <button class=\"aira-button aira-button--link\" type=\"button\" data-copy-value=\""
                        + attr(SmallGroupSeriesComparison.copyText(name, registrationUrl))
                        + "\">Copy link</button>");
            }
            out.println("            </td>");
            boolean follows = memberId != null && followingIds != null && followingIds.contains(memberId);
            out.println("            <td>" + (follows ? "✓" : "—") + "</td>");
            if (meetingsColumn) {
                out.println("            <td>" + meetingsCell(row) + "</td>");
            }
            if (canEdit) {
                out.println("            <td><button class=\"aira-button aira-button--link\" type=\"button\" data-dialog-open=\"remove-participant\" data-record-id=\""
                        + row.participant().getEsSmallGroupParticipantId() + "\" data-dialog-title=\"Remove "
                        + InitiativeHtml.esc(name) + "\" aria-label=\"Remove " + InitiativeHtml.esc(name)
                        + "\">×</button></td>");
            }
            out.println("          </tr>");
        }
        out.println("        </tbody></table></div>");
    }

    /** Section 5.3: "Can't attend 3 of 6", flagged when they'll miss two or more. */
    private static String meetingsCell(ParticipantRow row) {
        String invites = row.invites() == null ? ""
                : "<br><span class=\"aira-meta\">" + InitiativeHtml.esc(row.invites()) + "</span>";
        return answersCell(row) + invites;
    }

    private static String answersCell(ParticipantRow row) {
        org.airahub.interophub.service.SmallGroupMeetingRules.Summary summary = row.meetings();
        if (summary == null) {
            return "<span class=\"aira-meta\">Not answered</span>";
        }
        String text = InitiativeHtml.esc(org.airahub.interophub.service.SmallGroupMeetingRules.organizerLabel(summary));
        if (summary.missesMany()) {
            return "<span class=\"aira-badge aira-badge--warning\">" + text + "</span>"
                    + (row.participant().getGroupKeptAt() != null
                            ? "<br><span class=\"aira-meta\">Chose to stay in the group</span>" : "");
        }
        return text;
    }

    private static void bringIn(PrintWriter out, String base, EsInitiative initiative, PeopleToBringIn.Page page,
            String filter, boolean canEdit) {
        out.println("      <section class=\"aira-table-panel\"><div class=\"aira-table-panel__header\"><div>");
        out.println("        <h2 class=\"aira-table-panel__title\">People to bring in</h2>");
        if (page != null) {
            out.println("        <p class=\"aira-table-panel__description\">" + page.total() + " people · "
                    + page.registeredCount() + " registered · " + page.followsCount() + " follow the topic · "
                    + page.onInitiativeCount() + " on the initiative</p>");
        }
        out.println("      </div></div>");
        out.println("      <div class=\"aira-cluster\" role=\"group\" aria-label=\"Filter people to bring in\">");
        filterLink(out, base, filter, "", "All");
        filterLink(out, base, filter, "registered", "Registered");
        filterLink(out, base, filter, "follows", "Follows topic");
        filterLink(out, base, filter, "initiative", "On initiative");
        out.println("      </div>");
        if (page == null || page.filteredTotal() == 0) {
            out.println("      <p class=\"aira-meta\">No one else to bring in.</p></section>");
            return;
        }
        out.println("      <div class=\"aira-table-wrap\"><table class=\"aira-table aira-table--compact\"><thead><tr>");
        out.println("        <th scope=\"col\">Name</th><th scope=\"col\">Organization</th><th scope=\"col\">On initiative</th>");
        out.println("        <th scope=\"col\">Registered for series</th><th scope=\"col\">Follows topic</th>");
        if (canEdit) {
            out.println("        <th scope=\"col\"><span class=\"aira-visually-hidden\">Add</span></th>");
        }
        out.println("      </tr></thead><tbody>");
        for (PeopleToBringIn.Row row : page.rows()) {
            out.println("        <tr><th scope=\"row\" class=\"aira-table__cell--primary\">" + InitiativeHtml.esc(row.name())
                    + "</th>");
            out.println("          <td>" + InitiativeHtml.esc(row.organization()) + "</td>");
            out.println("          <td>" + InitiativeHtml.esc(row.initiativeStatus()) + "</td>");
            out.println("          <td>" + InitiativeHtml.esc(row.registrationLabel()) + "</td>");
            out.println("          <td>" + (row.follows() ? "✓" : "—") + "</td>");
            if (canEdit) {
                out.println("          <td><form method=\"post\" action=\"" + InitiativeHtml.esc(base) + "\">");
                out.println("            <input type=\"hidden\" name=\"action\" value=\"add-participant\" />");
                out.println("            <input type=\"hidden\" name=\"personSource\" value=\""
                        + (row.memberId() != null ? "ROSTER" : row.userId() != null ? "ACCOUNT" : "KNOWN") + "\" />");
                out.println("            <input type=\"hidden\" name=\"memberId\" value=\""
                        + (row.memberId() == null ? "" : row.memberId()) + "\" />");
                out.println("            <input type=\"hidden\" name=\"userId\" value=\""
                        + (row.userId() == null ? "" : row.userId()) + "\" />");
                out.println("            <input type=\"hidden\" name=\"email\" value=\"" + InitiativeHtml.esc(row.email())
                        + "\" />");
                out.println("            <button class=\"aira-button aira-button--small aira-button--secondary\" type=\"submit\">Add</button>");
                out.println("          </form></td>");
            }
            out.println("        </tr>");
        }
        out.println("      </tbody></table></div>");
        if (page.pages() > 1) {
            out.println("      <p class=\"aira-cluster\">");
            for (int number = 1; number <= page.pages(); number++) {
                String href = base + bringQuery(filter, number);
                if (number == page.page()) {
                    out.println("        <span>" + number + "</span>");
                } else {
                    out.println("        <a href=\"" + InitiativeHtml.esc(href) + "\">" + number + "</a>");
                }
            }
            out.println("      </p>");
        }
        out.println("      </section>");
    }

    private static void filterLink(PrintWriter out, String base, String current, String value, String label) {
        boolean on = (value.isEmpty() && (current == null || current.isBlank())) || value.equals(current);
        out.println("        <a class=\"aira-button aira-button--small "
                + (on ? "aira-button--secondary" : "aira-button--ghost") + "\" href=\""
                + InitiativeHtml.esc(base + bringQuery(value, 1)) + "\"" + (on ? " aria-current=\"true\"" : "") + ">"
                + InitiativeHtml.esc(label) + "</a>");
    }

    private static String bringQuery(String filter, int page) {
        StringBuilder query = new StringBuilder("?");
        if (filter != null && !filter.isBlank()) {
            query.append("bringIn=").append(filter).append('&');
        }
        query.append("bringPage=").append(page);
        return query.toString();
    }

    private static void newDialog(PrintWriter out, String contextPath, String base, EsInitiative initiative,
            List<EsTopic> topics, List<EsTopicMeeting> seriesChoices, List<EsSmallGroup> copySources, FormInput input) {
        String id = "new-small-group";
        InitiativePageRenderer.dialogStart(out, id, "New Small Group", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">New Small Group</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"" + InitiativeHtml.esc(base)
                + "\" data-series-form data-context=\"" + InitiativeHtml.esc(contextPath) + "\">");
        InitiativePageRenderer.formError(out, input, "create-small-group");
        out.println("          <input type=\"hidden\" name=\"action\" value=\"create-small-group\" />");
        textField(out, "newGroupName", "name", "Name", input.value("create-small-group", "name", ""), 200, true);
        String defaultTopic = initiative.getPrimaryEsTopicId() == null ? "" : String.valueOf(initiative.getPrimaryEsTopicId());
        topicSelect(out, "newTopicId", "topicId", topics, input.value("create-small-group", "topicId", defaultTopic));
        seriesSelect(out, "newSeriesId", seriesChoices, input.value("create-small-group", "seriesId", ""));
        out.println("          <p class=\"aira-meta\" data-series-empty hidden>This topic has no meeting series. <a data-series-create href=\"#\">Create a series</a>, then come back and choose it. A Small Group can be saved without one.</p>");
        statusSelect(out, "newStatus", input.value("create-small-group", "status", EsSmallGroup.Status.PLANNING.name()));
        dateRow(out, "newCycleStart", "cycleStartDate", "Cycle start", input.value("create-small-group", "cycleStartDate", ""),
                "newWorkingDay", "workingDayDate", "Working day", input.value("create-small-group", "workingDayDate", ""),
                "newCloseout", "closeoutDate", "Closeout", input.value("create-small-group", "closeoutDate", ""));
        areas(out, "create-small-group", null, input);
        textField(out, "newCharter", "charterUrl", "Charter URL", input.value("create-small-group", "charterUrl", ""), 2048, false);
        areaField(out, "newDescription", "description", "Description", input.value("create-small-group", "description", ""));
        if (!copySources.isEmpty()) {
            out.println("          <div class=\"aira-field\"><label for=\"copyFromId\">Copy participants from</label>");
            out.println("            <select class=\"aira-select\" id=\"copyFromId\" name=\"copyFromId\">");
            out.println("              <option value=\"\">Do not copy</option>");
            for (EsSmallGroup source : copySources) {
                String selected = String.valueOf(source.getEsSmallGroupId())
                        .equals(input.value("create-small-group", "copyFromId", "")) ? " selected" : "";
                out.println("              <option value=\"" + source.getEsSmallGroupId() + "\"" + selected + ">"
                        + InitiativeHtml.esc(source.getSmallGroupName()) + "</option>");
            }
            out.println("            </select></div>");
        }
        InitiativePageRenderer.dialogActions(out, id, "Create Small Group");
        out.println("        </form></dialog>");
    }

    private static void copyDialog(PrintWriter out, String base, List<EsSmallGroup> earlierGroups) {
        String id = "copy-participants";
        InitiativePageRenderer.dialogStart(out, id, "Copy participants", FormInput.none());
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Copy participants</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"" + InitiativeHtml.esc(base) + "\">");
        out.println("          <input type=\"hidden\" name=\"action\" value=\"copy-participants\" />");
        out.println("          <div class=\"aira-field\"><label for=\"copyFromId\">Copy participants from an earlier Small Group</label>");
        out.println("            <select class=\"aira-select\" id=\"copyFromId\" name=\"copyFromId\" required>");
        out.println("              <option value=\"\">Choose a Small Group</option>");
        for (EsSmallGroup earlier : earlierGroups) {
            out.println("              <option value=\"" + earlier.getEsSmallGroupId() + "\">"
                    + InitiativeHtml.esc(earlier.getSmallGroupName()) + "</option>");
        }
        out.println("            </select></div>");
        InitiativePageRenderer.dialogActions(out, id, "Copy participants");
        out.println("        </form></dialog>");
    }

    private static void addDialog(PrintWriter out, String contextPath, String base, EsInitiative initiative,
            FormInput input) {
        String id = "add-participant";
        InitiativePageRenderer.dialogStart(out, id, "Add participant", input, true);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Add participant</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"" + InitiativeHtml.esc(base) + "\">");
        InitiativePageRenderer.formError(out, input, "add-participant");
        out.println("          <input type=\"hidden\" name=\"action\" value=\"add-participant\" />");
        InitiativePageRenderer.personSearch(out, contextPath, initiative.getInitiativeCode(), "participant", input,
                "add-participant", true);
        InitiativePageRenderer.organizationField(out, contextPath, initiative.getInitiativeCode(), "participant", input,
                "add-participant", "", null);
        String chosenLevel = input.value("add-participant", "level", EsSmallGroupParticipant.Level.GROUP.name());
        out.println("          <div class=\"aira-field\"><label for=\"participantLevel\">Level</label>");
        out.println("            <select class=\"aira-select\" id=\"participantLevel\" name=\"level\">");
        out.println("              <option value=\"GROUP\"" + ("REVIEWER".equals(chosenLevel) ? "" : " selected")
                + ">Group: attends the meetings and takes on assignments</option>");
        out.println("              <option value=\"REVIEWER\"" + ("REVIEWER".equals(chosenLevel) ? " selected" : "")
                + ">Reviewer: reviews what the group produces</option>");
        out.println("            </select></div>");
        textField(out, "participantRole", "role", "Role or team", input.value("add-participant", "role", ""), 200, false);
        out.println("          <p class=\"aira-meta\">Someone who is not on the roster is added as joined. This does not send email.</p>");
        InitiativePageRenderer.dialogActions(out, id, "Add");
        out.println("        </form></dialog>");
    }


    private static void removeDialog(PrintWriter out, String base, FormInput input) {
        String id = "remove-participant";
        InitiativePageRenderer.dialogStart(out, id, "Remove participant", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\" data-dialog-heading>Remove participant</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"" + InitiativeHtml.esc(base) + "\">");
        InitiativePageRenderer.formError(out, input, "remove-participant");
        out.println("          <input type=\"hidden\" name=\"action\" value=\"remove-participant\" />");
        out.println("          <input data-record-id type=\"hidden\" name=\"participantId\" value=\""
                + InitiativeHtml.esc(input.value("remove-participant", "participantId", "")) + "\" />");
        textField(out, "removeNote", "note", "Note", input.value("remove-participant", "note", ""), 500, false);
        out.println("          <p class=\"aira-meta\">Removing someone leaves their topic follows as they are.</p>");
        InitiativePageRenderer.dialogActions(out, id, "Remove");
        out.println("        </form></dialog>");
    }

    /**
     * Small Group design, Sections 5.1 and 5.4: whether people can answer on the
     * participation page, its link, and when Group registration closes.
     */
    private static void participation(PrintWriter out, String base, EsSmallGroup group, String participationUrl,
            List<SmallGroupCampaignService.Summary> campaigns, ZoneId zone, boolean canEdit, FormInput input) {
        boolean accepting = SmallGroupParticipationRules.accepting(group.isParticipationOpen(), group.getStatus());
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"participation-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"participation-title\">Participation page and invitations</h2>");
        if (canEdit) {
            out.println("          <div class=\"aira-cluster\">");
            out.println("            <button class=\"aira-button aira-button--small aira-button--secondary\" type=\"button\""
                    + " data-dialog-open=\"participation\">Open or close it, close date</button>");
            if (!accepting) {
                out.println("            <button class=\"aira-button aira-button--small aira-button--secondary\""
                        + " type=\"button\" disabled title=\"Open the participation page first\">Invite people</button>");
            }
            if (accepting) {
                out.println("            <a class=\"aira-button aira-button--small aira-button--primary\" href=\""
                        + attr(base + "/invite") + "\">Invite people</a>");
                out.println("            <button class=\"aira-button aira-button--small aira-button--ghost\""
                        + " type=\"button\" data-dialog-open=\"invite-link\">Personal invitation link</button>");
            }
            if (campaigns != null && !campaigns.isEmpty() || accepting) {
                out.println("            <a class=\"aira-button aira-button--small aira-button--secondary\" href=\""
                        + attr(base + "/coverage") + "\">Coverage</a>");
            }
            out.println("          </div>");
        }
        out.println("        </div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        String state;
        if (accepting) {
            state = "Open: anyone with the link, or who sees Take part on the group's topic, can say whether they"
                    + " want to be in the Group, review, keep following, or decline.";
        } else if (group.isParticipationOpen()) {
            state = "Closed, because the Small Group is " + group.getStatus().getLabel().toLowerCase(java.util.Locale.ROOT)
                    + ".";
        } else {
            state = "Not open yet. Only the people who run this Small Group can see the page. Open it before"
                    + " you invite people.";
        }
        out.println("          <p>" + InitiativePageRenderer.badge(accepting ? "ACTIVE" : "PLANNING",
                accepting ? "Open" : "Not open") + " " + InitiativeHtml.esc(state) + "</p>");
        if (participationUrl != null) {
            out.println("          <p><a class=\"aira-inline-link\" href=\"" + attr(participationUrl) + "\">"
                    + InitiativeHtml.esc(participationUrl) + "</a> <button class=\"aira-button aira-button--small"
                    + " aira-button--ghost\" type=\"button\" data-copy-value=\"" + attr(participationUrl)
                    + "\">Copy link</button></p>");
        }
        out.println("          <p>" + InitiativeHtml.esc(group.getGroupRegistrationClosesAt() == null
                ? "Group registration has no close date, so it stays open. Reviewers can sign up until the Small"
                        + " Group is closed."
                : "Group registration " + (SmallGroupParticipationRules.groupClosed(group.getGroupRegistrationClosesAt(),
                        java.time.LocalDateTime.now()) ? "closed " : "closes ")
                        + ReviewTimes.full(group.getGroupRegistrationClosesAt(), zone)
                        + ". After that, only the Group choice goes away; you can still add people to the Group here.")
                + "</p>");
        if (canEdit) {
            campaigns(out, base, campaigns, accepting);
        }
        out.println("        </div>");
        out.println("      </section>");
        if (canEdit) {
            participationDialog(out, group, zone, input);
            if (accepting) {
                inviteLinkDialog(out, input);
            }
        }
    }

    /** Section 8.1: the invitations sent so far, with how far each has got. */
    private static void campaigns(PrintWriter out, String base, List<SmallGroupCampaignService.Summary> campaigns,
            boolean accepting) {
        if (campaigns == null || campaigns.isEmpty()) {
            if (accepting) {
                out.println("          <p class=\"aira-meta\">No invitations sent yet. Invite people emails each"
                        + " person their own link, and shows them a banner and an Action needed item when they sign"
                        + " in.</p>");
            }
            return;
        }
        out.println("          <div class=\"aira-table-wrap\"><table class=\"aira-table\"><caption>Invitations"
                + "</caption><thead><tr>");
        out.println("            <th scope=\"col\">Sent</th><th scope=\"col\">By</th><th scope=\"col\">Emailed</th>"
                + "<th scope=\"col\">Waiting to send</th><th scope=\"col\">Answered</th><th scope=\"col\">Bounced</th>"
                + "<th scope=\"col\">Reminder</th>"
                + (accepting ? "<th scope=\"col\"><span class=\"aira-visually-hidden\">Actions</span></th>" : ""));
        out.println("          </tr></thead><tbody>");
        for (SmallGroupCampaignService.Summary summary : campaigns) {
            EsSmallGroupCampaign campaign = summary.campaign();
            String sent = summary.sent()
                    ? ReviewTimes.date(campaign.getSentAt() != null ? campaign.getSentAt() : campaign.getCreatedAt())
                    : "Sends " + ReviewTimes.date(campaign.getSendAt());
            out.println("            <tr><td>" + InitiativeHtml.esc(sent)
                    + "</td><td>" + InitiativeHtml.esc(summary.createdBy() == null ? "" : summary.createdBy())
                    + "</td><td>" + summary.invited() + "</td><td>" + summary.waiting() + "</td><td>"
                    + summary.answered() + "</td><td>" + summary.bounced() + "</td><td>"
                    + InitiativeHtml.esc(reminderText(summary)) + "</td>"
                    + (accepting ? "<td><a class=\"aira-inline-link\" href=\"" + attr(base + "/invite?campaign="
                            + campaign.getEsSmallGroupCampaignId()) + "\">Reminders and adding people</a></td>" : "")
                    + "</tr>");
        }
        out.println("          </tbody></table></div>");
    }

    /** "Planned for 5 January 2027", "3 sent, last on 6 January 2027", or "None". */
    static String reminderText(SmallGroupCampaignService.Summary summary) {
        EsSmallGroupCampaign campaign = summary.campaign();
        StringBuilder text = new StringBuilder();
        if (summary.reminded() > 0) {
            text.append(summary.reminded()).append(" sent, last on ").append(ReviewTimes.date(summary.lastReminded()));
        }
        if (campaign.getReminderAt() != null && campaign.getReminderSentAt() == null) {
            text.append(text.length() == 0 ? "Planned for " : "; planned for ")
                    .append(ReviewTimes.date(campaign.getReminderAt()));
        }
        return text.length() == 0 ? "None" : text.toString();
    }

    /** Section 5.5: a link that opens the participation page as one person, without signing in. */
    private static void inviteLinkDialog(PrintWriter out, FormInput input) {
        String id = "invite-link";
        InitiativePageRenderer.dialogStart(out, id, "Personal invitation link", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Personal invitation link</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"\">");
        InitiativePageRenderer.formError(out, input, id);
        out.println("          <input type=\"hidden\" name=\"action\" value=\"" + id + "\" />");
        out.println("          <p class=\"aira-meta\">The link opens the participation page as this person, so they"
                + " can answer without signing in. Send it only to them. The general link above asks people for"
                + " their email instead.</p>");
        textField(out, "inviteEmail", "email", "Email", input.value(id, "email", ""), 254, true);
        InitiativePageRenderer.dialogActions(out, id, "Make the link");
        out.println("        </form></dialog>");
    }

    private static void participationDialog(PrintWriter out, EsSmallGroup group, ZoneId zone, FormInput input) {
        String id = "participation";
        String action = "save-participation";
        InitiativePageRenderer.dialogStart(out, id, "Participation page", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Participation page</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"\">");
        InitiativePageRenderer.formError(out, input, action);
        out.println("          <input type=\"hidden\" name=\"action\" value=\"" + action + "\" />");
        boolean open = "1".equals(input.value(action, "participationOpen", group.isParticipationOpen() ? "1" : ""));
        out.println("          <label class=\"aira-check\" for=\"participationOpen\"><input type=\"checkbox\""
                + " id=\"participationOpen\" name=\"participationOpen\" value=\"1\"" + (open ? " checked" : "")
                + "> <span>Open the participation page, so people can answer</span></label>");
        out.println("          <div class=\"aira-field\"><label for=\"groupRegistrationClosesAt\">Group registration"
                + " closes</label>");
        out.println("            <input class=\"aira-input\" type=\"datetime-local\" id=\"groupRegistrationClosesAt\""
                + " name=\"groupRegistrationClosesAt\" value=\"" + attr(input.value(action, "groupRegistrationClosesAt",
                        ReviewTimes.inputValue(group.getGroupRegistrationClosesAt(), zone))) + "\">");
        out.println("            <p class=\"aira-field-help\">In your time zone, " + InitiativeHtml.esc(ViewerTimeZones.label(zone.getId()))
                + ". Leave it empty and Group registration never closes. Reviewers can sign up until the Small Group"
                + " is closed either way.</p></div>");
        InitiativePageRenderer.dialogActions(out, id, "Save");
        out.println("        </form></dialog>");
    }

    private static void statusDialog(PrintWriter out, EsSmallGroup group, FormInput input) {
        String id = "group-status";
        InitiativePageRenderer.dialogStart(out, id, "Change status", input);
        out.println("        <h3 class=\"aira-dialog__title\" id=\"" + id + "-title\">Change status</h3>");
        out.println("        <form class=\"aira-form\" method=\"post\" action=\"\">");
        InitiativePageRenderer.formError(out, input, "group-status");
        out.println("          <input type=\"hidden\" name=\"action\" value=\"group-status\" />");
        statusSelect(out, "groupStatus", input.value("group-status", "status", group.getStatus().name()));
        textField(out, "statusNote", "note", "Note", input.value("group-status", "note", ""), 500, false);
        InitiativePageRenderer.dialogActions(out, id, "Update status");
        out.println("        </form></dialog>");
    }

    private static void topicSelect(PrintWriter out, String id, String name, List<EsTopic> topics, String selected) {
        out.println("          <div class=\"aira-field\"><label for=\"" + id + "\">Topic</label>");
        out.println("            <select class=\"aira-select\" id=\"" + id + "\" name=\"" + name
                + "\" data-topic-select required>");
        for (EsTopic topic : topics) {
            String mark = String.valueOf(topic.getEsTopicId()).equals(selected) ? " selected" : "";
            out.println("              <option value=\"" + topic.getEsTopicId() + "\"" + mark + ">"
                    + InitiativeHtml.esc(topic.getTopicName()) + "</option>");
        }
        out.println("            </select></div>");
    }

    private static void seriesSelect(PrintWriter out, String id, List<EsTopicMeeting> seriesChoices, String selected) {
        out.println("          <div class=\"aira-field\"><label for=\"" + id + "\">Meeting series</label>");
        out.println("            <select class=\"aira-select\" id=\"" + id + "\" name=\"seriesId\" data-series-select>");
        out.println("              <option value=\"\">No series yet</option>");
        for (EsTopicMeeting series : seriesChoices) {
            String mark = String.valueOf(series.getEsTopicMeetingId()).equals(selected) ? " selected" : "";
            out.println("              <option value=\"" + series.getEsTopicMeetingId() + "\" data-topic-id=\""
                    + series.getEsTopicId() + "\"" + mark + ">" + InitiativeHtml.esc(series.getMeetingName())
                    + "</option>");
        }
        out.println("            </select></div>");
    }

    private static void guideSelect(PrintWriter out, String id, List<SmallGroupQueries.GuideChoice> guideChoices,
            String selected) {
        out.println("          <div class=\"aira-field\"><label for=\"" + id + "\">Topic Reference</label>");
        out.println("            <select class=\"aira-select\" id=\"" + id + "\" name=\"guideDocumentId\" data-guide-select"
                + " aria-describedby=\"" + id + "-hint\">");
        out.println("              <option value=\"\">None</option>");
        for (SmallGroupQueries.GuideChoice guide : guideChoices) {
            String mark = String.valueOf(guide.guideDocumentId()).equals(selected) ? " selected" : "";
            String label = guide.title() + (guide.smallGroupType() ? " (Small Group Topic Reference)" : "");
            out.println("              <option value=\"" + guide.guideDocumentId() + "\" data-topic-id=\""
                    + guide.topicId() + "\"" + mark + ">" + InitiativeHtml.esc(label) + "</option>");
        }
        out.println("            </select>");
        out.println("            <p class=\"aira-field-help\" id=\"" + id + "-hint\">The group's own Topic Reference, registered on its topic."
                + " Write it from the Small Group type (<code>--reference-type small-group</code>).</p></div>");
    }

    static String guideHref(String contextPath, SmallGroupQueries.GuideChoice guide) {
        return contextPath + "/guide/open?doc=" + java.net.URLEncoder.encode(guide.documentKey(),
                java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void statusSelect(PrintWriter out, String id, String selected) {
        out.println("          <div class=\"aira-field\"><label for=\"" + id + "\">Status</label>");
        out.println("            <select class=\"aira-select\" id=\"" + id + "\" name=\"status\" required>");
        for (EsSmallGroup.Status status : EsSmallGroup.Status.values()) {
            String mark = status.name().equals(selected) ? " selected" : "";
            out.println("              <option value=\"" + status.name() + "\"" + mark + ">"
                    + InitiativeHtml.esc(status.getLabel()) + "</option>");
        }
        out.println("            </select></div>");
    }

    private static void areas(PrintWriter out, String action, String stored, FormInput input) {
        List<String> chosen = SmallGroupParticipantRules.splitProductAreas(
                input.failed(action) ? input.posted("productArea") : stored);
        out.println("          <fieldset class=\"aira-fieldset\"><legend>Product areas</legend>");
        for (String[] area : PRODUCT_AREAS) {
            boolean on = chosen.contains(area[0]);
            out.println("            <label class=\"aira-check\"><input type=\"checkbox\" name=\"productArea\" value=\""
                    + area[0] + "\"" + (on ? " checked" : "") + " /><span>" + area[1] + "</span></label>");
        }
        out.println("          </fieldset>");
    }

    private static void textField(PrintWriter out, String id, String name, String label, String value, int maxLength,
            boolean required) {
        String type = "charterUrl".equals(name) ? "url" : "text";
        out.println("          <div class=\"aira-field\"><label for=\"" + id + "\">" + label + "</label>");
        out.println("            <input class=\"aira-input\" id=\"" + id + "\" name=\"" + name + "\" type=\"" + type
                + "\"" + (required ? " required" : "") + " maxlength=\"" + maxLength + "\" value=\""
                + InitiativeHtml.esc(value) + "\" /></div>");
    }

    private static void areaField(PrintWriter out, String id, String name, String label, String value) {
        out.println("          <div class=\"aira-field\"><label for=\"" + id + "\">" + label + "</label>");
        out.println("            <textarea class=\"aira-textarea\" id=\"" + id + "\" name=\"" + name + "\">"
                + InitiativeHtml.esc(value) + "</textarea></div>");
    }

    private static void dateRow(PrintWriter out, String id1, String name1, String label1, String value1, String id2,
            String name2, String label2, String value2, String id3, String name3, String label3, String value3) {
        out.println("          <div class=\"aira-field-row\">");
        dateField(out, id1, name1, label1, value1);
        dateField(out, id2, name2, label2, value2);
        dateField(out, id3, name3, label3, value3);
        out.println("          </div>");
    }

    private static void dateField(PrintWriter out, String id, String name, String label, String value) {
        out.println("            <div class=\"aira-field\"><label for=\"" + id + "\">" + label + "</label>");
        out.println("              <input class=\"aira-input\" id=\"" + id + "\" name=\"" + name
                + "\" type=\"date\" value=\"" + InitiativeHtml.esc(value) + "\" /></div>");
    }

    private static EsTopicMeeting selected(List<EsTopicMeeting> seriesChoices, Long seriesId) {
        if (seriesId == null) {
            return null;
        }
        for (EsTopicMeeting series : seriesChoices) {
            if (seriesId.equals(series.getEsTopicMeetingId())) {
                return series;
            }
        }
        return null;
    }

    private static String summaryLine(EsSmallGroup group) {
        StringBuilder line = new StringBuilder();
        String dates = cycle(group);
        if (!"Dates not set".equals(dates)) {
            line.append("Cycle ").append(dates);
        }
        if (group.getWorkingDayDate() != null) {
            if (line.length() > 0) {
                line.append(" · ");
            }
            line.append("Working day ").append(InitiativePageRenderer.DATE_FORMAT.format(group.getWorkingDayDate()));
        }
        String areas = areaLabels(group.getPrimaryProductAreas());
        if (!areas.isEmpty()) {
            if (line.length() > 0) {
                line.append(" · ");
            }
            line.append(areas);
        }
        return line.toString();
    }

    private static String cycle(EsSmallGroup group) {
        String start = group.getCycleStartDate() == null ? ""
                : InitiativePageRenderer.DATE_FORMAT.format(group.getCycleStartDate());
        String end = group.getCloseoutDate() == null ? ""
                : InitiativePageRenderer.DATE_FORMAT.format(group.getCloseoutDate());
        if (start.isEmpty() && end.isEmpty()) {
            return "Dates not set";
        }
        if (start.isEmpty()) {
            return "Through " + end;
        }
        if (end.isEmpty()) {
            return "From " + start;
        }
        return start + " – " + end;
    }

    private static String areaLabels(String stored) {
        List<String> codes = SmallGroupParticipantRules.splitProductAreas(stored);
        if (codes.isEmpty()) {
            return "";
        }
        StringBuilder labels = new StringBuilder();
        for (String code : codes) {
            if (labels.length() > 0) {
                labels.append(", ");
            }
            labels.append(labelOf(code));
        }
        return labels.toString();
    }

    private static String labelOf(String code) {
        for (String[] area : PRODUCT_AREAS) {
            if (area[0].equals(code)) {
                return area[1];
            }
        }
        return code;
    }

    private static String iso(java.time.LocalDate date) {
        return date == null ? "" : date.toString();
    }

    private static String contextOf(String base) {
        int hub = base.indexOf("/es/initiatives/");
        return hub < 0 ? "" : base.substring(0, hub);
    }

    private static String attr(String value) {
        return InitiativeHtml.esc(value).replace("\n", "&#10;").replace("\r", "");
    }
}
