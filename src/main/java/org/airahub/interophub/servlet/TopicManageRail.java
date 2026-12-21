package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import org.airahub.interophub.dao.EsCommentDao;
import org.airahub.interophub.dao.EsMeetingAgendaItemDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicCurationDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.EsTopicRelationshipDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.EsTopicSupporterDao;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.StarterPacketService;
import org.airahub.interophub.service.TopicSpaceAccessService;
import org.immregistries.aira.web.AiraContextConfig;

/**
 * Puts the "Manage This Topic" rail ({@link TopicManageNavRenderer}) on a
 * topic-management page: works out what the viewer may see, computes the
 * counts and wraps the page's main content in the shared right-rail layout.
 *
 * <pre>
 * TopicManageRail.openLayout(out);
 * ... the page's main content ...
 * TopicManageRail.closeLayout(out, contextPath, viewer, topic, TopicManagePage.EDIT);
 * </pre>
 *
 * The page's outer container should be {@code aira-container--wide} so the rail has room.
 */
final class TopicManageRail {

    private static final AuthFlowService AUTH = new AuthFlowService();
    private static final TopicSpaceAccessService ACCESS = new TopicSpaceAccessService();
    private static final StarterPacketService STARTER_PACKETS = new StarterPacketService();
    private static final EsTopicDao TOPICS = new EsTopicDao();
    private static final EsTopicSpaceDao SPACES = new EsTopicSpaceDao();
    private static final EsTopicMeetingDao SERIES = new EsTopicMeetingDao();
    private static final EsSubscriptionDao SUBSCRIPTIONS = new EsSubscriptionDao();
    private static final EsMeetingAgendaItemDao AGENDA_ITEMS = new EsMeetingAgendaItemDao();
    private static final EsMeetingDao MEETINGS = new EsMeetingDao();
    private static final EsCommentDao COMMENTS = new EsCommentDao();
    private static final EsTopicRelationshipDao RELATIONSHIPS = new EsTopicRelationshipDao();
    private static final EsTopicCurationDao CURATIONS = new EsTopicCurationDao();
    private static final EsTopicSupporterDao SUPPORTERS = new EsTopicSupporterDao();

    private TopicManageRail() {
    }

    /** The topic, for pages that only have its id. */
    static EsTopic findTopic(Long topicId) {
        return TOPICS.findById(topicId).orElse(null);
    }

    /** The Topics/Meetings context row for the topic's space, as on the other topic pages. */
    static AiraContextConfig topicsContext(EsTopic topic) {
        EsTopicSpace space = topic == null || topic.getEsTopicSpaceId() == null ? null
                : SPACES.findById(topic.getEsTopicSpaceId()).orElse(null);
        return InteropAiraPageFactory.topicsMeetingsContext(space != null ? space.getSpaceName() : "InteropHub",
                space != null ? space.getSpaceCode() : null, true, false);
    }

    /** What this viewer may see on the rail for this topic. */
    static TopicManageNavRenderer.RailOptions options(String contextPath, User viewer, EsTopic topic) {
        boolean isAdmin = AUTH.isAdminUser(viewer);
        boolean isSpaceAdmin = ACCESS.canAdministerSpace(viewer, topic.getEsTopicSpaceId());
        return new TopicManageNavRenderer.RailOptions(isAdmin, ACCESS.canEditTopic(viewer, topic),
                STARTER_PACKETS.canAccess(viewer, topic), isSpaceAdmin ? meetingPollsHref(contextPath, topic) : null);
    }

    /** The topic's meeting series' polls in its space's admin pages, or null when it has no series. */
    private static String meetingPollsHref(String contextPath, EsTopic topic) {
        EsTopicMeeting series = SERIES.findByTopicId(topic.getEsTopicId()).orElse(null);
        EsTopicSpace space = topic.getEsTopicSpaceId() == null ? null
                : SPACES.findById(topic.getEsTopicSpaceId()).orElse(null);
        if (series == null || space == null) {
            return null;
        }
        return contextPath + AdminSpacesServlet.spaceHref(space.getSpaceCode(), AdminSpacesServlet.Tab.POLLS)
                + "?series=" + series.getEsTopicMeetingId();
    }

    static TopicManageNavRenderer.TopicManageCounts counts(User viewer, EsTopic topic) {
        return TopicManageNavRenderer.computeCounts(topic.getEsTopicId(), viewer, SUBSCRIPTIONS, AGENDA_ITEMS,
                MEETINGS, COMMENTS, RELATIONSHIPS, CURATIONS, SUPPORTERS, ACCESS);
    }

    /** The "Manage This Topic" card, with the given view or page highlighted (either may be null). */
    static void renderCard(PrintWriter out, String contextPath, User viewer, EsTopic topic,
            TopicManageView activeView, TopicManagePage activePage, boolean includeViewTopicLink) {
        TopicManageNavRenderer.render(out, contextPath, topic.getEsTopicId(), activeView, activePage,
                includeViewTopicLink, counts(viewer, topic), options(contextPath, viewer, topic));
    }

    /** Starts the right-rail layout and its main column. */
    static void openLayout(PrintWriter out) {
        out.println("      <div class=\"aira-right-rail-layout\">");
        out.println("        <div class=\"aira-stack\">");
    }

    /** Ends the main column, writes the rail and ends the layout. */
    static void closeLayout(PrintWriter out, String contextPath, User viewer, EsTopic topic,
            TopicManagePage activePage) {
        out.println("        </div>");
        out.println("        <aside class=\"aira-right-rail\" aria-label=\"Topic management\">");
        renderCard(out, contextPath, viewer, topic, null, activePage, true);
        out.println("        </aside>");
        out.println("      </div>");
    }
}
