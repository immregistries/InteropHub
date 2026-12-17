package org.airahub.interophub.dao;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.config.HibernateUtil;

/**
 * Read-only counts and short lists for the admin Overview ({@code /admin})
 * and the People &gt; Space roles page. Everything here is a plain SQL read
 * across several tables, so it lives in one place instead of a finder on each
 * entity's DAO.
 */
public class AdminDashboardDao {

    /** A Dandelion sync item still PENDING after this long is reported as stuck. */
    public static final int STALE_PENDING_SYNC_HOURS = 1;
    public static final int RECENT_DAYS = 7;
    public static final int NEW_USER_DAYS = 30;
    public static final int RECENT_SPACE_LIMIT = 5;
    private static final int LIST_LIMIT = 10;

    public record SpaceRef(String code, String name) {
    }

    public record DraftCampaign(String campaignCode, String campaignName, SpaceRef space) {
    }

    public record SyncProblem(SpaceRef space, long failed, long stalePending) {
    }

    public record FailedSignInEmail(String email, LocalDateTime eventAt, String error) {
    }

    public record FailedCalendarInvites(Long meetingId, String meetingName, long count) {
    }

    public record OpenReviewRound(Long topicId, String documentKey, String documentTitle, String roundLabel,
            String state, LocalDateTime closesAt) {
    }

    public record RecentSpace(SpaceRef space, LocalDateTime updatedAt, long topics, long members) {
    }

    /** Needs-attention items; each list or count is empty/zero when all is well. */
    public record Attention(List<DraftCampaign> draftCampaigns, List<SyncProblem> syncProblems,
            long failedCommunications, long overdueCommunications, long failedSignInEmailCount,
            List<FailedSignInEmail> failedSignInEmails, List<FailedCalendarInvites> failedCalendarInvites,
            List<OpenReviewRound> openReviewRounds) {

        public boolean isEmpty() {
            return draftCampaigns.isEmpty() && syncProblems.isEmpty() && failedCommunications == 0
                    && overdueCommunications == 0 && failedSignInEmailCount == 0
                    && failedCalendarInvites.isEmpty() && openReviewRounds.isEmpty();
        }
    }

    public record Counts(long spaces, long topics, long activeCampaigns, long users, long newUsers, long admins,
            long spaceAdmins, long spaceMembers, long emailsSentRecently, long scheduledCommunications,
            long draftBundles, long apps, long appLoginsRecently) {
    }

    public record Snapshot(Attention attention, Counts counts, List<RecentSpace> recentSpaces) {
    }

    /** One ACTIVE Topic Space membership, for People &gt; Space roles. */
    public record SpaceRole(Long userId, String personName, String email, SpaceRef space, String role,
            String source, LocalDateTime since) {
    }

    public Snapshot loadSnapshot(LocalDateTime now) {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return new Snapshot(loadAttention(session, now), loadCounts(session, now), loadRecentSpaces(session));
        }
    }

    public List<SpaceRole> findActiveSpaceRoles() {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<Object[]> rows = rows(session,
                    "SELECT u.user_id, u.display_name, u.first_name, u.last_name, u.email, s.space_code,"
                            + " s.space_name, m.role, m.member_source, m.created_at"
                            + " FROM es_topic_space_member m"
                            + " JOIN auth_user u ON u.user_id = m.user_id"
                            + " JOIN es_topic_space s ON s.es_topic_space_id = m.es_topic_space_id"
                            + " WHERE m.member_status = 'ACTIVE'"
                            + " ORDER BY CASE WHEN m.role = 'ADMIN' THEN 0 ELSE 1 END, s.space_name,"
                            + " COALESCE(u.display_name, u.email), m.es_topic_space_member_id",
                    Map.of(), 0);
            List<SpaceRole> roles = new ArrayList<>();
            for (Object[] r : rows) {
                roles.add(new SpaceRole(toLong(r[0]), personName(str(r[1]), str(r[2]), str(r[3])), str(r[4]),
                        new SpaceRef(str(r[5]), str(r[6])), str(r[7]), str(r[8]), toDateTime(r[9])));
            }
            return roles;
        }
    }

    // ---------------------------------------------------------------- needs attention

    private Attention loadAttention(org.hibernate.Session session, LocalDateTime now) {
        List<DraftCampaign> drafts = new ArrayList<>();
        for (Object[] r : rows(session,
                "SELECT c.campaign_code, c.campaign_name, s.space_code, s.space_name FROM es_campaign c"
                        + " LEFT JOIN es_topic_space s ON s.es_topic_space_id = c.es_topic_space_id"
                        + " WHERE c.status = 'DRAFT' ORDER BY c.es_campaign_id DESC",
                Map.of(), LIST_LIMIT)) {
            drafts.add(new DraftCampaign(str(r[0]), str(r[1]), spaceRef(r[2], r[3])));
        }

        List<SyncProblem> sync = new ArrayList<>();
        for (Object[] r : rows(session,
                "SELECT s.space_code, s.space_name,"
                        + " SUM(CASE WHEN q.status = 'FAILED' THEN 1 ELSE 0 END),"
                        + " SUM(CASE WHEN q.status = 'PENDING' AND q.created_at < :staleBefore THEN 1 ELSE 0 END)"
                        + " FROM dandelion_sync_queue q"
                        + " LEFT JOIN es_topic_space s ON s.es_topic_space_id = q.es_topic_space_id"
                        + " WHERE q.status = 'FAILED' OR (q.status = 'PENDING' AND q.created_at < :staleBefore)"
                        + " GROUP BY s.space_code, s.space_name ORDER BY s.space_name",
                Map.of("staleBefore", now.minusHours(STALE_PENDING_SYNC_HOURS)), 0)) {
            sync.add(new SyncProblem(spaceRef(r[0], r[1]), toLong(r[2]), toLong(r[3])));
        }

        long failedComms = count(session,
                "SELECT COUNT(*) FROM es_meeting_communication WHERE status = 'FAILED'", Map.of());
        long overdueComms = count(session,
                "SELECT COUNT(*) FROM es_meeting_communication"
                        + " WHERE status IN ('DRAFT', 'SCHEDULED') AND scheduled_send_at < :now",
                Map.of("now", now));

        Map<String, Object> recent = Map.of("since", now.minusDays(RECENT_DAYS));
        String failedSignInWhere = " FROM auth_magic_link_send_event"
                + " WHERE event_type = 'SMTP_SEND_FAILED' AND event_at >= :since";
        long failedSignInCount = count(session, "SELECT COUNT(*)" + failedSignInWhere, recent);
        List<FailedSignInEmail> failedSignIns = new ArrayList<>();
        if (failedSignInCount > 0) {
            for (Object[] r : rows(session,
                    "SELECT email_normalized, event_at, error_message" + failedSignInWhere
                            + " ORDER BY event_at DESC",
                    recent, LIST_LIMIT)) {
                failedSignIns.add(new FailedSignInEmail(str(r[0]), toDateTime(r[1]), str(r[2])));
            }
        }

        List<FailedCalendarInvites> invites = new ArrayList<>();
        for (Object[] r : rows(session,
                "SELECT m.es_meeting_id, m.meeting_name, COUNT(*) FROM es_meeting_calendar_invite i"
                        + " JOIN es_meeting m ON m.es_meeting_id = i.es_meeting_id"
                        + " WHERE i.state = 'FAILED' AND (m.scheduled_end IS NULL OR m.scheduled_end >= :now)"
                        + " GROUP BY m.es_meeting_id, m.meeting_name ORDER BY m.scheduled_start",
                Map.of("now", now), LIST_LIMIT)) {
            invites.add(new FailedCalendarInvites(toLong(r[0]), str(r[1]), toLong(r[2])));
        }

        List<OpenReviewRound> rounds = new ArrayList<>();
        for (Object[] r : rows(session,
                "SELECT d.es_topic_id, d.document_key, d.title, r.label, r.state, r.closes_at"
                        + " FROM es_guide_review_round r"
                        + " JOIN es_guide_document d ON d.guide_document_id = r.guide_document_id"
                        + " WHERE r.state IN ('OPEN', 'PAST_DUE')"
                        + " ORDER BY CASE WHEN r.state = 'PAST_DUE' THEN 0 ELSE 1 END, r.closes_at",
                Map.of(), LIST_LIMIT)) {
            rounds.add(new OpenReviewRound(toLong(r[0]), str(r[1]), str(r[2]), str(r[3]), str(r[4]),
                    toDateTime(r[5])));
        }

        return new Attention(drafts, sync, failedComms, overdueComms, failedSignInCount, failedSignIns, invites,
                rounds);
    }

    // ---------------------------------------------------------------- area counts

    private Counts loadCounts(org.hibernate.Session session, LocalDateTime now) {
        Map<String, Object> none = Map.of();
        Map<String, Object> recent = Map.of("since", now.minusDays(RECENT_DAYS));
        return new Counts(
                count(session, "SELECT COUNT(*) FROM es_topic_space", none),
                count(session, "SELECT COUNT(*) FROM es_topic", none),
                count(session, "SELECT COUNT(*) FROM es_campaign WHERE status = 'ACTIVE'", none),
                count(session, "SELECT COUNT(*) FROM auth_user", none),
                count(session, "SELECT COUNT(*) FROM auth_user WHERE created_at >= :since",
                        Map.of("since", now.minusDays(NEW_USER_DAYS))),
                count(session, "SELECT COUNT(*) FROM auth_user WHERE is_admin = 1", none),
                count(session, "SELECT COUNT(*) FROM es_topic_space_member"
                        + " WHERE member_status = 'ACTIVE' AND role = 'ADMIN'", none),
                count(session, "SELECT COUNT(*) FROM es_topic_space_member"
                        + " WHERE member_status = 'ACTIVE' AND role = 'MEMBER'", none),
                count(session, "SELECT COUNT(*) FROM email_send_log WHERE sent_at >= :since", recent),
                count(session, "SELECT COUNT(*) FROM es_meeting_communication WHERE status = 'SCHEDULED'", none),
                count(session, "SELECT COUNT(*) FROM es_communication_bundle WHERE status = 'DRAFT'", none),
                count(session, "SELECT COUNT(*) FROM app_registry", none),
                count(session, "SELECT COUNT(*) FROM app_login_event WHERE logged_in_at >= :since", recent));
    }

    private List<RecentSpace> loadRecentSpaces(org.hibernate.Session session) {
        List<RecentSpace> spaces = new ArrayList<>();
        for (Object[] r : rows(session,
                "SELECT s.space_code, s.space_name, s.updated_at,"
                        + " (SELECT COUNT(*) FROM es_topic t WHERE t.es_topic_space_id = s.es_topic_space_id),"
                        + " (SELECT COUNT(*) FROM es_topic_space_member m"
                        + "   WHERE m.es_topic_space_id = s.es_topic_space_id AND m.member_status = 'ACTIVE')"
                        + " FROM es_topic_space s ORDER BY s.updated_at DESC, s.es_topic_space_id DESC",
                Map.of(), RECENT_SPACE_LIMIT)) {
            spaces.add(new RecentSpace(spaceRef(r[0], r[1]), toDateTime(r[2]), toLong(r[3]), toLong(r[4])));
        }
        return spaces;
    }

    // ---------------------------------------------------------------- helpers

    private static long count(org.hibernate.Session session, String sql, Map<String, Object> params) {
        var query = session.createNativeQuery(sql, Object.class);
        params.forEach(query::setParameter);
        return toLong(query.getSingleResult());
    }

    private static List<Object[]> rows(org.hibernate.Session session, String sql, Map<String, Object> params,
            int limit) {
        var query = session.createNativeQuery(sql, Object[].class);
        params.forEach(query::setParameter);
        if (limit > 0) {
            query.setMaxResults(limit);
        }
        return query.getResultList();
    }

    private static SpaceRef spaceRef(Object code, Object name) {
        return code == null ? null : new SpaceRef(str(code), str(name));
    }

    public static String personName(String displayName, String firstName, String lastName) {
        if (displayName != null && !displayName.isBlank()) {
            return displayName.trim();
        }
        String full = ((firstName == null ? "" : firstName.trim()) + " "
                + (lastName == null ? "" : lastName.trim())).trim();
        return full.isEmpty() ? null : full;
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }

    private static long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static LocalDateTime toDateTime(Object value) {
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        return null;
    }
}
