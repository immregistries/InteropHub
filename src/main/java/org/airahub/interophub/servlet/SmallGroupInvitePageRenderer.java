package org.airahub.interophub.servlet;

import java.io.PrintWriter;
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
 * With a campaign, the same page adds people to it: they get its email.
 */
final class SmallGroupInvitePageRenderer {

    static final String PREVIEW = "invite-preview";
    static final String SEND = "invite-send";

    /** The form as filled in. {@code campaign}: adding people to this campaign, or null for a new one. */
    record Form(List<Long> topicIds, List<String> statuses, String emails, String note,
            EsSmallGroupCampaign campaign) {
    }

    private SmallGroupInvitePageRenderer() {
    }

    static void page(PrintWriter out, String smallGroupBase, EsInitiative initiative, EsSmallGroup group,
            EsTopic groupTopic, EsTopic primaryTopic, List<EsTopic> otherTopics, Map<Long, String> topicNames,
            Form form, SmallGroupCampaignService.Preview preview, String sentBy, FormInput input) {
        boolean adding = form.campaign() != null;
        String title = adding ? "Add people to the invitation" : "Invite people";
        out.println("      <p><a class=\"aira-inline-link\" href=\"" + attr(smallGroupBase) + "\">"
                + InitiativeHtml.esc(group.getSmallGroupName()) + "</a></p>");
        out.println("      <div class=\"aira-page-header\"><div>");
        out.println("        <h1 class=\"aira-page-title\">" + InitiativeHtml.esc(title) + "</h1>");
        out.println("        <p class=\"aira-page-intro\">" + InitiativeHtml.esc(adding
                ? "Invited " + ReviewTimes.date(form.campaign().getCreatedAt())
                        + (sentBy == null ? "" : " by " + sentBy) + ". The people you add get the same email."
                : "Each person gets their own link to the participation page, with a button for each choice.")
                + "</p>");
        out.println("      </div></div>");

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
                + " id=\"audience-title\">Who</h2></div>");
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
        out.println("          <div class=\"aira-cluster\">");
        out.println("            <button class=\"aira-button aira-button--secondary\" type=\"submit\" name=\"action\""
                + " value=\"" + PREVIEW + "\">Preview</button>");
        out.println("          </div>");
        out.println("        </div>");
        out.println("      </section>");

        if (preview != null) {
            previewSection(out, preview);
        }
        out.println("      </form>");
    }

    private static void previewSection(PrintWriter out, SmallGroupCampaignService.Preview preview) {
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
                    + " value=\"" + SEND + "\">Send " + ReviewTimes.count(count, "invitation", "invitations")
                    + " now</button>");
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
