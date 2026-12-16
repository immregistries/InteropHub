package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupCampaign;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.service.EmailLayout;
import org.airahub.interophub.service.EmailService;
import org.airahub.interophub.service.ReviewTimes;
import org.airahub.interophub.service.SmallGroupCampaignAudience;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Candidate;
import org.airahub.interophub.service.SmallGroupCampaignService;

/**
 * Small Group design, Section 8.1: the Invite people page. Staff choose the
 * audience and write a note, preview who gets it and the email itself, then send.
 * With a campaign, the same page adds people to it (they get its email), changes
 * when it sends and its one planned reminder, sends a reminder now, and marks an
 * email bounced (piece 5b).
 */
final class SmallGroupInvitePageRenderer {

    static final String PREVIEW = "invite-preview";
    static final String SEND = "invite-send";
    static final String SCHEDULE = "invite-schedule";
    static final String SEND_NOW = "invite-send-now";
    static final String REMIND = "invite-remind";
    static final String BOUNCED = "invite-bounced";

    /**
     * The form as filled in. {@code campaign}: adding people to this campaign, or
     * null for a new one. {@code later}, {@code sendAt}, {@code reminderAt}: when a
     * new one sends, as typed.
     */
    record Form(List<Long> topicIds, List<String> statuses, String emails, String note,
            EsSmallGroupCampaign campaign, boolean later, String sendAt, String reminderAt) {
    }

    private SmallGroupInvitePageRenderer() {
    }

    static void page(PrintWriter out, String smallGroupBase, EsInitiative initiative, EsSmallGroup group,
            EsTopic groupTopic, EsTopic primaryTopic, List<EsTopic> otherTopics, Map<Long, String> topicNames,
            Form form, SmallGroupCampaignService.Preview preview, SmallGroupCampaignService.Summary summary,
            ZoneId zone, FormInput input) {
        boolean adding = form.campaign() != null;
        String sentBy = summary == null ? null : summary.createdBy();
        String title = adding ? "Invitation of " + ReviewTimes.date(form.campaign().getCreatedAt()) : "Invite people";
        out.println("      <p><a class=\"aira-inline-link\" href=\"" + attr(smallGroupBase) + "\">"
                + InitiativeHtml.esc(group.getSmallGroupName()) + "</a></p>");
        out.println("      <div class=\"aira-page-header\"><div>");
        out.println("        <h1 class=\"aira-page-title\">" + InitiativeHtml.esc(title) + "</h1>");
        out.println("        <p class=\"aira-page-intro\">" + InitiativeHtml.esc(adding
                ? (summary != null && summary.sent() ? "Invited " : "Scheduled ")
                        + ReviewTimes.date(form.campaign().getCreatedAt())
                        + (sentBy == null ? "" : " by " + sentBy) + "."
                : "Each person gets their own link to the participation page, with a button for each choice.")
                + "</p>");
        out.println("      </div></div>");
        if (adding) {
            InitiativePageRenderer.formError(out, input, SCHEDULE);
            InitiativePageRenderer.formError(out, input, SEND_NOW);
            InitiativePageRenderer.formError(out, input, REMIND);
            sending(out, smallGroupBase, form.campaign(), summary, zone, input);
        }

        out.println("      <form class=\"aira-form aira-stack\" method=\"post\" action=\"" + attr(smallGroupBase
                + "/invite" + (adding ? "?campaign=" + form.campaign().getEsSmallGroupCampaignId() : "")) + "\">");
        InitiativePageRenderer.formError(out, input, PREVIEW);
        InitiativePageRenderer.formError(out, input, SEND);
        if (adding) {
            out.println("        <input type=\"hidden\" name=\"campaign\" value=\""
                    + form.campaign().getEsSmallGroupCampaignId() + "\" />");
        }

        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"audience-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"audience-title\">" + (adding ? "Add people" : "Who") + "</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        if (adding) {
            out.println("          <p>" + InitiativeHtml.esc(audienceSentence(form, topicNames)) + " Anyone new in"
                    + " that audience is added too.</p>");
            for (Long topicId : form.topicIds()) {
                out.println("          <input type=\"hidden\" name=\"topicIds\" value=\"" + topicId + "\" />");
            }
            for (String status : form.statuses()) {
                out.println("          <input type=\"hidden\" name=\"statuses\" value=\"" + attr(status) + "\" />");
            }
        } else {
            out.println("          <fieldset class=\"aira-fieldset\"><legend>Followers of these topics</legend>");
            topicCheck(out, groupTopic, form.topicIds(), "the group's topic");
            if (primaryTopic != null && (groupTopic == null
                    || !primaryTopic.getEsTopicId().equals(groupTopic.getEsTopicId()))) {
                topicCheck(out, primaryTopic, form.topicIds(), "the initiative's primary topic");
            }
            Long extra = null;
            for (Long topicId : form.topicIds()) {
                if ((groupTopic == null || !topicId.equals(groupTopic.getEsTopicId()))
                        && (primaryTopic == null || !topicId.equals(primaryTopic.getEsTopicId()))) {
                    extra = topicId;
                }
            }
            out.println("            <div class=\"aira-field\"><label for=\"extraTopic\">And another topic</label>");
            out.println("              <select class=\"aira-select\" id=\"extraTopic\" name=\"topicIds\">");
            out.println("                <option value=\"\">None</option>");
            for (EsTopic topic : otherTopics) {
                out.println("                <option value=\"" + topic.getEsTopicId() + "\""
                        + (topic.getEsTopicId().equals(extra) ? " selected" : "") + ">"
                        + InitiativeHtml.esc(topic.getTopicName()) + "</option>");
            }
            out.println("              </select></div>");
            out.println("          </fieldset>");
            out.println("          <fieldset class=\"aira-fieldset\"><legend>People on the initiative roster</legend>");
            out.println("            <div class=\"aira-cluster\">");
            for (EsInitiativeMember.MemberStatus status : EsInitiativeMember.MemberStatus.values()) {
                String id = "status-" + status.name();
                out.println("              <label class=\"aira-check\" for=\"" + id + "\"><input type=\"checkbox\""
                        + " id=\"" + id + "\" name=\"statuses\" value=\"" + status.name() + "\""
                        + (form.statuses().contains(status.name()) ? " checked" : "") + "> <span>"
                        + InitiativeHtml.esc(status.getLabel()) + "</span></label>");
            }
            out.println("            </div>");
            out.println("          </fieldset>");
        }
        out.println("          <div class=\"aira-field\"><label for=\"inviteEmails\">" + (adding ? "People to add"
                : "Individual people") + "</label>");
        out.println("            <textarea class=\"aira-textarea\" id=\"inviteEmails\" name=\"emails\" rows=\"4\">"
                + InitiativeHtml.esc(form.emails()) + "</textarea>");
        out.println("            <p class=\"aira-field-help\">Email addresses, one per line or separated by commas.</p>"
                + "</div>");
        out.println("          <p class=\"aira-meta\">People who already answered, were already invited, opted out of"
                + " all email, unfollowed the group's topic or the primary topic, or run this initiative are left out"
                + " and counted.</p>");
        out.println("        </div>");
        out.println("      </section>");

        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"message-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"message-title\">Message</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        if (adding) {
            out.println("          <p>" + InitiativeHtml.esc(form.note() == null || form.note().isBlank()
                    ? "This invitation has no note from you; it is the standard invitation."
                    : "Your note is kept as it was sent.") + "</p>");
        } else {
            out.println("          <div class=\"aira-field\"><label for=\"inviteNote\">A note from you</label>");
            out.println("            <textarea class=\"aira-textarea\" id=\"inviteNote\" name=\"note\" rows=\"6\""
                    + " maxlength=\"4000\">" + InitiativeHtml.esc(form.note()) + "</textarea>");
            out.println("            <p class=\"aira-field-help\">It goes above the standard invitation. Plain text;"
                    + " a blank line starts a new paragraph. The email comes from you via InteropHub, and replies"
                    + " go to you.</p></div>");
        }
        if (adding) {
            previewButton(out);
        }
        out.println("        </div>");
        out.println("      </section>");

        if (!adding) {
            when(out, form, zone);
        }
        if (preview != null) {
            previewSection(out, preview, sendLabel(form, preview.result().recipients().size()));
        }
        out.println("      </form>");
        if (adding) {
            bounced(out, smallGroupBase, form.campaign(), input);
        }
    }

    private static void previewButton(PrintWriter out) {
        out.println("          <div class=\"aira-cluster\">");
        out.println("            <button class=\"aira-button aira-button--secondary\" type=\"submit\" name=\"action\""
                + " value=\"" + PREVIEW + "\">Preview</button>");
        out.println("          </div>");
    }

    /** A new campaign: send now or later, and the one planned reminder. */
    private static void when(PrintWriter out, Form form, ZoneId zone) {
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"when-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"when-title\">When</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        out.println("          <fieldset class=\"aira-fieldset\"><legend>Send the invitation</legend>");
        out.println("            <label class=\"aira-radio\" for=\"when-now\"><input type=\"radio\" id=\"when-now\""
                + " name=\"when\" value=\"now\"" + (form.later() ? "" : " checked") + "> <span>Now</span></label>");
        out.println("            <label class=\"aira-radio\" for=\"when-later\"><input type=\"radio\""
                + " id=\"when-later\" name=\"when\" value=\"later\"" + (form.later() ? " checked" : "")
                + "> <span>Later, at this time</span></label>");
        out.println("            <div class=\"aira-field\"><label for=\"sendAt\">Send at</label>");
        out.println("              <input class=\"aira-input\" type=\"datetime-local\" id=\"sendAt\" name=\"sendAt\""
                + " value=\"" + attr(form.sendAt()) + "\"></div>");
        out.println("          </fieldset>");
        out.println("          <div class=\"aira-field\"><label for=\"reminderAt\">Reminder</label>");
        out.println("            <input class=\"aira-input\" type=\"datetime-local\" id=\"reminderAt\""
                + " name=\"reminderAt\" value=\"" + attr(form.reminderAt()) + "\">");
        out.println("            <p class=\"aira-field-help\">Optional. One reminder goes to everyone who hasn't"
                + " answered by then, at least a day after the invitation. You can send more by hand later. Times are"
                + " " + attr(zone.getId()) + ".</p></div>");
        previewButton(out);
        out.println("        </div>");
        out.println("      </section>");
    }

    static String sendLabel(Form form, int count) {
        if (form.campaign() != null) {
            return "Add " + ReviewTimes.count(count, "person", "people");
        }
        String invitations = ReviewTimes.count(count, "invitation", "invitations");
        return form.later() ? "Schedule " + invitations : "Send " + invitations + " now";
    }

    /** A campaign: when it sends, its planned reminder, and a reminder now. */
    private static void sending(PrintWriter out, String smallGroupBase, EsSmallGroupCampaign campaign,
            SmallGroupCampaignService.Summary summary, ZoneId zone, FormInput input) {
        String action = attr(smallGroupBase + "/invite?campaign=" + campaign.getEsSmallGroupCampaignId());
        boolean sent = summary != null && summary.sent();
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"sending-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"sending-title\">Sending and reminder</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        out.println("          <p>" + InitiativeHtml.esc(statusSentence(campaign, summary, zone)) + "</p>");
        out.println("          <form class=\"aira-form aira-stack aira-stack--compact\" method=\"post\" action=\""
                + action + "\">");
        out.println("            <input type=\"hidden\" name=\"campaign\" value=\"" + campaign.getEsSmallGroupCampaignId()
                + "\" />");
        if (!sent) {
            out.println("            <div class=\"aira-field\"><label for=\"sendAt\">Send at</label>");
            out.println("              <input class=\"aira-input\" type=\"datetime-local\" id=\"sendAt\""
                    + " name=\"sendAt\" value=\"" + attr(input.value(SCHEDULE, "sendAt",
                            ReviewTimes.inputValue(campaign.getSendAt(), zone))) + "\"></div>");
        }
        if (campaign.getReminderSentAt() == null) {
            out.println("            <div class=\"aira-field\"><label for=\"reminderAt\">Planned reminder</label>");
            out.println("              <input class=\"aira-input\" type=\"datetime-local\" id=\"reminderAt\""
                    + " name=\"reminderAt\" value=\"" + attr(input.value(SCHEDULE, "reminderAt",
                            ReviewTimes.inputValue(campaign.getReminderAt(), zone))) + "\">");
            out.println("              <p class=\"aira-field-help\">Leave it blank for no planned reminder. Times are "
                    + attr(zone.getId()) + ".</p></div>");
        }
        out.println("            <div class=\"aira-cluster\">");
        if (!sent || campaign.getReminderSentAt() == null) {
            out.println("              <button class=\"aira-button aira-button--secondary\" type=\"submit\""
                    + " name=\"action\" value=\"" + SCHEDULE + "\">Save</button>");
        }
        if (!sent) {
            out.println("              <button class=\"aira-button aira-button--primary\" type=\"submit\""
                    + " name=\"action\" value=\"" + SEND_NOW + "\">Send now</button>");
        } else if (summary.remindable() > 0) {
            out.println("              <button class=\"aira-button aira-button--primary\" type=\"submit\""
                    + " name=\"action\" value=\"" + REMIND + "\">Send a reminder now to "
                    + ReviewTimes.count(summary.remindable(), "person", "people") + "</button>");
        }
        out.println("            </div>");
        if (sent) {
            out.println("            <p class=\"aira-meta\">A reminder goes to people who were emailed the invitation,"
                    + " haven't answered, and weren't emailed in the last day; bounced emails are left out.</p>");
        }
        out.println("          </form>");
        out.println("        </div>");
        out.println("      </section>");
    }

    /** "Sent 15 December 2026 to 27 people. 3 reminded, last on 18 December 2026. Planned reminder: ..." */
    static String statusSentence(EsSmallGroupCampaign campaign, SmallGroupCampaignService.Summary summary,
            ZoneId zone) {
        StringBuilder text = new StringBuilder();
        if (summary != null && summary.sent()) {
            text.append("Emailed to ").append(ReviewTimes.count(summary.invited(), "person", "people"));
            if (campaign.getSentAt() != null) {
                text.append(" from ").append(ReviewTimes.date(campaign.getSentAt()));
            }
            text.append(".");
            if (summary.waiting() > 0) {
                text.append(" ").append(summary.waiting()).append(" waiting to send.");
            }
            text.append(" ").append(summary.answered()).append(" answered.");
            if (summary.reminded() > 0) {
                text.append(" ").append(ReviewTimes.count(summary.reminded(), "person", "people"))
                        .append(" reminded, last on ").append(ReviewTimes.date(summary.lastReminded())).append(".");
            }
        } else {
            text.append("Sends ").append(ReviewTimes.full(campaign.getSendAt(), zone)).append(", to ")
                    .append(ReviewTimes.count(summary == null ? 0 : summary.waiting(), "person", "people"))
                    .append(" so far.");
        }
        if (campaign.getReminderSentAt() != null) {
            text.append(" The planned reminder went on ").append(ReviewTimes.date(campaign.getReminderSentAt()))
                    .append(".");
        } else if (campaign.getReminderAt() != null) {
            text.append(" Planned reminder: ").append(ReviewTimes.full(campaign.getReminderAt(), zone)).append(".");
        } else {
            text.append(" No reminder planned.");
        }
        return text.toString();
    }

    /** Section 8.2: an invitation email came back undeliverable. */
    private static void bounced(PrintWriter out, String smallGroupBase, EsSmallGroupCampaign campaign,
            FormInput input) {
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"bounced-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"bounced-title\">An email bounced</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        out.println("          <form class=\"aira-form aira-stack aira-stack--compact\" method=\"post\" action=\""
                + attr(smallGroupBase + "/invite?campaign=" + campaign.getEsSmallGroupCampaignId()) + "\">");
        InitiativePageRenderer.formError(out, input, BOUNCED);
        out.println("            <input type=\"hidden\" name=\"campaign\" value=\"" + campaign.getEsSmallGroupCampaignId()
                + "\" />");
        out.println("            <div class=\"aira-field\"><label for=\"bouncedEmail\">Email address</label>");
        out.println("              <input class=\"aira-input\" type=\"email\" id=\"bouncedEmail\" name=\"email\""
                + " maxlength=\"254\" required value=\"" + attr(input.value(BOUNCED, "email", "")) + "\">");
        out.println("              <p class=\"aira-field-help\">When an invitation comes back undeliverable, enter the"
                + " address. It is counted as bounced and gets no reminders. Addresses the mail server refuses are"
                + " marked for you.</p></div>");
        out.println("            <div class=\"aira-cluster\"><button class=\"aira-button aira-button--secondary\""
                + " type=\"submit\" name=\"action\" value=\"" + BOUNCED + "\">Mark bounced</button></div>");
        out.println("          </form>");
        out.println("        </div>");
        out.println("      </section>");
    }

    private static void previewSection(PrintWriter out, SmallGroupCampaignService.Preview preview,
            String sendLabel) {
        SmallGroupCampaignAudience.Result result = preview.result();
        int count = result.recipients().size();
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"preview-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"preview-title\">Preview</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        StringBuilder who = new StringBuilder(ReviewTimes.count(count, "person gets", "people get"))
                .append(" the invitation");
        if (!result.bySource().isEmpty()) {
            who.append(" (");
            boolean first = true;
            for (Map.Entry<SmallGroupCampaignAudience.Source, Integer> entry : result.bySource().entrySet()) {
                who.append(first ? "" : ", ").append(entry.getKey().label().toLowerCase(java.util.Locale.ROOT))
                        .append(": ").append(entry.getValue());
                first = false;
            }
            who.append(")");
        }
        who.append(".");
        out.println("          <p><strong>" + InitiativeHtml.esc(who.toString()) + "</strong>"
                + (result.skippedSentence() == null ? ""
                        : " Left out: " + InitiativeHtml.esc(result.skippedSentence()) + ".")
                + "</p>");
        if (count > 0) {
            out.println("          <details><summary>Who gets it</summary>");
            out.println("            <div class=\"aira-table-wrap\"><table class=\"aira-table\"><thead><tr>"
                    + "<th scope=\"col\">Name</th><th scope=\"col\">Email</th><th scope=\"col\">From</th>"
                    + "</tr></thead><tbody>");
            for (Candidate candidate : result.recipients()) {
                out.println("              <tr><td>" + InitiativeHtml.esc(candidate.name()) + "</td><td>"
                        + InitiativeHtml.esc(candidate.email()) + "</td><td>"
                        + InitiativeHtml.esc(candidate.source().label()) + "</td></tr>");
            }
            out.println("            </tbody></table></div>");
            out.println("          </details>");
            EmailService email = new EmailService();
            EmailLayout.Rendered rendered = email.render(preview.sample());
            EmailService.InternetAddressView from = email.resolveFrom(preview.sample());
            out.println("          <dl class=\"aira-meta\">");
            out.println("            <div><dt>From</dt><dd>" + InitiativeHtml.esc(from.name() + " <"
                    + from.address() + ">") + "</dd></div>");
            if (preview.sample().replyTo() != null) {
                out.println("            <div><dt>Replies go to</dt><dd>" + InitiativeHtml.esc(preview.sample().replyTo())
                        + "</dd></div>");
            }
            out.println("            <div><dt>Subject</dt><dd>" + InitiativeHtml.esc(preview.sample().subject())
                    + "</dd></div>");
            out.println("            <div><dt>Shown for</dt><dd>" + InitiativeHtml.esc(preview.sample().to())
                    + " (each person gets their own link)</dd></div>");
            out.println("          </dl>");
            // The email in a sandboxed frame: its styles can't leak into this page, and no scripts run.
            out.println("          <iframe title=\"The invitation email\" sandbox=\"allow-popups\" srcdoc=\""
                    + attr(rendered.html()) + "\" style=\"width:100%;height:48rem;border:1px solid #cccccb;"
                    + "background:#ffffff;\"></iframe>");
            out.println("          <div class=\"aira-cluster\">");
            out.println("            <button class=\"aira-button aira-button--primary\" type=\"submit\" name=\"action\""
                    + " value=\"" + SEND + "\">" + InitiativeHtml.esc(sendLabel) + "</button>");
            out.println("            <span class=\"aira-meta\">If you change anything above, preview again first.</span>");
            out.println("          </div>");
        }
        out.println("        </div>");
        out.println("      </section>");
    }

    private static void topicCheck(PrintWriter out, EsTopic topic, List<Long> chosen, String what) {
        if (topic == null) {
            return;
        }
        String id = "topic-" + topic.getEsTopicId();
        out.println("            <label class=\"aira-check\" for=\"" + id + "\"><input type=\"checkbox\" id=\"" + id
                + "\" name=\"topicIds\" value=\"" + topic.getEsTopicId() + "\""
                + (chosen.contains(topic.getEsTopicId()) ? " checked" : "") + "> <span>"
                + InitiativeHtml.esc(topic.getTopicName()) + " <span class=\"aira-meta\">(" + InitiativeHtml.esc(what)
                + ")</span></span></label>");
    }

    /** "Sent to followers of Indiana School Interop and Prospect people on the roster." */
    static String audienceSentence(Form form, Map<Long, String> topicNames) {
        StringBuilder text = new StringBuilder("Sent to ");
        boolean any = false;
        if (!form.topicIds().isEmpty()) {
            text.append("followers of ");
            for (int i = 0; i < form.topicIds().size(); i++) {
                text.append(i == 0 ? "" : i == form.topicIds().size() - 1 ? " and " : ", ")
                        .append(topicNames.getOrDefault(form.topicIds().get(i), "topic " + form.topicIds().get(i)));
            }
            any = true;
        }
        if (!form.statuses().isEmpty()) {
            text.append(any ? "; " : "");
            for (int i = 0; i < form.statuses().size(); i++) {
                text.append(i == 0 ? "" : i == form.statuses().size() - 1 ? " and " : ", ")
                        .append(EsInitiativeMember.MemberStatus.labelOf(form.statuses().get(i)));
            }
            text.append(" people on the roster");
            any = true;
        }
        if (!any) {
            text.append("people added by email");
        }
        return text.append(".").toString();
    }

    private static String attr(String value) {
        return InitiativeHtml.esc(value);
    }
}
