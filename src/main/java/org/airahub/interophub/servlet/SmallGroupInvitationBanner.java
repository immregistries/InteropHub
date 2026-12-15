package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.model.User;
import org.airahub.interophub.model.UserAction;
import org.airahub.interophub.service.SmallGroupInvitationActionSource;
import org.airahub.interophub.service.UserActionQueueService;

/**
 * Small Group design, Sections 5.2 and 8.1: the banner a signed-in person a campaign
 * invited sees on the group topic and the initiative's primary topic, until they
 * answer or snooze the invitation. The same item is in their Action needed queue.
 */
final class SmallGroupInvitationBanner {

    private static final Logger LOGGER = Logger.getLogger(SmallGroupInvitationBanner.class.getName());

    private SmallGroupInvitationBanner() {
    }

    static void render(PrintWriter out, String contextPath, User viewer, Long topicId) {
        if (viewer == null || topicId == null) {
            return;
        }
        try {
            SmallGroupInvitationActionSource source = new SmallGroupInvitationActionSource();
            UserActionQueueService queue = new UserActionQueueService();
            LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
            for (SmallGroupInvitationActionSource.Pending pending : source.pending(viewer)) {
                if (!pending.onTopic(topicId)) {
                    continue;
                }
                UserAction action = new UserAction(SmallGroupInvitationActionSource.SOURCE,
                        String.valueOf(pending.group().getEsSmallGroupId()), null, null, null, null, null, false, true);
                if (queue.isSnoozed(viewer.getUserId(), action, nowUtc)) {
                    continue;
                }
                out.println("          <section class=\"aira-alert aira-alert--info\" role=\"status\">");
                out.println("            <p class=\"aira-alert__title\">You're invited to the "
                        + esc(pending.group().getSmallGroupName()) + " work group</p>");
                out.println("            <div class=\"aira-cluster\">");
                out.println("              <a class=\"aira-button aira-button--primary aira-button--small\" href=\""
                        + esc(contextPath + SmallGroupInvitationActionSource.href(pending.group().getEsSmallGroupId()))
                        + "\">Tell us what you'd like to do</a>");
                out.println("              <form method=\"post\" action=\"" + esc(contextPath + "/action-queue/state")
                        + "\">");
                out.println("                <input type=\"hidden\" name=\"source\" value=\""
                        + SmallGroupInvitationActionSource.SOURCE + "\">");
                out.println("                <input type=\"hidden\" name=\"key\" value=\""
                        + pending.group().getEsSmallGroupId() + "\">");
                out.println("                <input type=\"hidden\" name=\"op\" value=\"snoozeNextWeek\">");
                out.println("                <input type=\"hidden\" name=\"return\" value=\"/es/topic/" + topicId + "\">");
                out.println("                <button type=\"submit\" class=\"aira-button aira-button--ghost"
                        + " aira-button--small\">Remind me next week</button>");
                out.println("              </form>");
                out.println("            </div>");
                out.println("          </section>");
            }
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not show Small Group invitations on topic " + topicId, ex);
        }
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
