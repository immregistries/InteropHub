package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.airahub.interophub.dao.EsCommentDao;
import org.airahub.interophub.dao.EsMeetingAgendaItemDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicCurationDao;
import org.airahub.interophub.dao.EsTopicRelationshipDao;
import org.airahub.interophub.dao.EsTopicSupporterDao;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAgendaItem;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.TopicSpaceAccessService;

/**
 * Renders the "Manage This Topic" navigation card linking to each
 * {@link TopicManageView} and each other topic-management page
 * ({@link TopicManagePage}), open to anyone who can edit the topic (its space's
 * admins, InteropHub admins and active Topic Champions/Support), plus a Meeting
 * Polls link for the space's admins. Shown on every topic-management page with
 * the current page highlighted, and on the topic detail page as a jump-off menu
 * (see {@link TopicManageRail}).
 */
final class TopicManageNavRenderer {

    private TopicManageNavRenderer() {
    }

    /** Counts shown next to each menu item, when greater than zero. */
    record TopicManageCounts(int followers, int meetings, int comments, int relationships, int curated,
            int supporters) {
        int forView(TopicManageView view) {
            return switch (view) {
                case FOLLOWERS -> followers;
                case MEETINGS -> meetings;
                case COMMENTS -> comments;
                case RELATIONSHIPS -> relationships;
                case CURATED -> curated;
                case SUPPORTERS -> supporters;
            };
        }
    }

    /**
     * Computes the counts shown in the nav menu. Cheap enough to run on every
     * page load regardless of which view (if any) is active.
     */
    static TopicManageCounts computeCounts(Long topicId, User viewer,
            EsSubscriptionDao subscriptionDao, EsMeetingAgendaItemDao agendaItemDao, EsMeetingDao meetingDao,
            EsCommentDao commentDao, EsTopicRelationshipDao relationshipDao, EsTopicCurationDao curationDao,
            EsTopicSupporterDao topicSupporterDao, TopicSpaceAccessService topicSpaceAccessService) {
        int followers = subscriptionDao.findActiveByTopicId(topicId).size();

        Set<Long> meetingIds = agendaItemDao.findByTopicId(topicId).stream()
                .map(EsMeetingAgendaItem::getEsMeetingId)
                .collect(Collectors.toSet());
        List<EsMeeting> meetings = new ArrayList<>();
        for (Long meetingId : meetingIds) {
            meetingDao.findById(meetingId).ifPresent(m -> {
                if (m.getStatus() != EsMeeting.MeetingStatus.CANCELLED) {
                    meetings.add(m);
                }
            });
        }
        int meetingCount = topicSpaceAccessService.filterVisibleMeetings(viewer, meetings).size();

        int comments = commentDao.findByTopicId(topicId).size();
        int relationships = topicSpaceAccessService
                .filterVisibleRelationships(viewer, relationshipDao.findByFromTopicId(topicId)).size();
        int curated = topicSpaceAccessService
                .filterVisibleCurations(viewer, curationDao.findByCuratorTopicId(topicId)).size();
        int supporters = topicSupporterDao.findByTopicId(topicId).size();

        return new TopicManageCounts(followers, meetingCount, comments, relationships, curated, supporters);
    }

    /**
     * What the viewer may see on the rail, besides the manage views everyone who
     * reaches it can open.
     *
     * @param isAdmin InteropHub admin (Supporters is admin-only)
     * @param canManageResources may open Orientation Resources
     * @param canManageStarterPackets may open Starter Packet
     * @param meetingPollsHref full link to the topic's meeting polls in its space, or null to hide it
     */
    record RailOptions(boolean isAdmin, boolean canManageResources, boolean canManageStarterPackets,
            String meetingPollsHref) {
    }

    static void render(PrintWriter out, String contextPath, Long topicId, TopicManageView activeView,
            TopicManagePage activePage, boolean includeViewTopicLink, TopicManageCounts counts, RailOptions options) {
        out.println("          <section class=\"aira-section-card\">");
        out.println(
                "            <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\">Manage This Topic</h2></div>");
        out.println("            <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        if (includeViewTopicLink) {
            out.println("              <a class=\"aira-recent-topic\" href=\"" + contextPath + "/es/topic/"
                    + topicId + "\">");
            out.println("                <span class=\"aira-recent-topic__title\">View Topic Page</span>");
            out.println("              </a>");
        }
        for (TopicManageView menuView : TopicManageView.values()) {
            // Supporter administration is admin-only, unlike the other manage views
            // which champions/support subscribers and space admins can also reach.
            if (menuView == TopicManageView.SUPPORTERS && !options.isAdmin()) {
                continue;
            }
            link(out, contextPath + "/es/topic-manage/" + topicId + "/" + menuView.slug, menuView.label,
                    counts.forView(menuView) > 0 ? String.valueOf(counts.forView(menuView)) : null,
                    menuView == activeView);
        }
        for (TopicManagePage menuPage : TopicManagePage.values()) {
            if (menuPage == TopicManagePage.RESOURCES && !options.canManageResources()) {
                continue;
            }
            if (menuPage == TopicManagePage.STARTER_PACKETS && !options.canManageStarterPackets()) {
                continue;
            }
            link(out, contextPath + menuPage.pathPrefix + topicId, menuPage.label, null, menuPage == activePage);
        }
        if (options.meetingPollsHref() != null) {
            link(out, options.meetingPollsHref(), "Meeting Polls", "Admin", false);
        }
        out.println("            </div>");
        out.println("          </section>");
    }

    private static void link(PrintWriter out, String href, String label, String meta, boolean current) {
        out.println("              <a class=\"aira-recent-topic\" href=\"" + href + "\""
                + (current ? " aria-current=\"page\"" : "") + ">");
        if (meta != null) {
            out.println("                <span><span class=\"aira-recent-topic__title\">" + label
                    + "</span><span class=\"aira-recent-topic__meta\">" + meta + "</span></span>");
        } else {
            out.println("                <span class=\"aira-recent-topic__title\">" + label + "</span>");
        }
        out.println("              </a>");
    }
}
