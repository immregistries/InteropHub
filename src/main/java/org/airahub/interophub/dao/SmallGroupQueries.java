package org.airahub.interophub.dao;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.json.JSONException;
import org.json.JSONObject;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsCommunicationBundle;
import org.airahub.interophub.model.EsGuideBuild;
import org.airahub.interophub.model.EsGuideDocument;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.EsTopicMeeting;

/**
 * Read-only lookups Small Groups need from topics, series, and bundles.
 * This does not create or change those records.
 */
public final class SmallGroupQueries {

    private SmallGroupQueries() {
    }

    public static List<EsTopicMeeting> seriesForTopic(Long topicId) {
        if (topicId == null) {
            return List.of();
        }
        return seriesForTopics(List.of(topicId));
    }

    public static List<EsTopicMeeting> seriesForTopics(Collection<Long> topicIds) {
        if (topicIds == null || topicIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsTopicMeeting m where m.esTopicId in :topicIds order by m.meetingName",
                    EsTopicMeeting.class)
                    .setParameter("topicIds", topicIds)
                    .getResultList();
        }
    }

    public static boolean topicHasOrientationBundle(Long topicId) {
        if (topicId == null) {
            return false;
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            Long count = session.createQuery(
                    "select count(b.bundleId) from EsCommunicationBundle b, EsCommunicationBundlePurpose p"
                            + " where b.purposeId = p.purposeId and p.purposeKey = :key"
                            + " and b.esTopicId = :topicId and b.status <> :retired",
                    Long.class)
                    .setParameter("key", "TOPIC_ORIENTATION")
                    .setParameter("topicId", topicId)
                    .setParameter("retired", EsCommunicationBundle.Status.RETIRED)
                    .uniqueResult();
            return count != null && count > 0;
        }
    }

    /** A published Starter Packet whose publish (or create) time falls in the cycle. */
    public static boolean starterPacketDuring(Long topicId, LocalDate cycleStart, LocalDate closeout) {
        if (topicId == null || cycleStart == null || closeout == null) {
            return false;
        }
        LocalDateTime start = cycleStart.atStartOfDay();
        LocalDateTime end = closeout.plusDays(1).atStartOfDay();
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            Long count = session.createQuery(
                    "select count(b.bundleId) from EsCommunicationBundle b, EsCommunicationBundlePurpose p"
                            + " where b.purposeId = p.purposeId and p.purposeKey = :key"
                            + " and b.esTopicId = :topicId and b.status = :published"
                            + " and ((b.publishedAt >= :start and b.publishedAt < :end)"
                            + " or (b.publishedAt is null and b.createdAt >= :start and b.createdAt < :end))",
                    Long.class)
                    .setParameter("key", "STARTER_PACKET")
                    .setParameter("topicId", topicId)
                    .setParameter("published", EsCommunicationBundle.Status.PUBLISHED)
                    .setParameter("start", start)
                    .setParameter("end", end)
                    .uniqueResult();
            return count != null && count > 0;
        }
    }

    /** The group's own guide and the newest round on it drawn from the group (Small Group design 6.4). */
    public record KickoffFacts(String documentKey, Long topicId, Integer roundNumber, String state, int reviewers,
            Long roundId) {
    }

    /** Null when the guide is not found. A cancelled round does not count. */
    public static KickoffFacts kickoff(Long guideDocumentId, Long smallGroupId) {
        if (guideDocumentId == null || smallGroupId == null) {
            return null;
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            EsGuideDocument document = session.get(EsGuideDocument.class, guideDocumentId);
            if (document == null) {
                return null;
            }
            List<org.airahub.interophub.model.EsGuideReviewRound> rounds = session.createQuery(
                    "from EsGuideReviewRound r where r.guideDocumentId = :doc and r.state <> 'CANCELLED'"
                            + " and exists (select s.reviewRoundSourceId from EsGuideReviewRoundSource s"
                            + " where s.reviewRoundId = r.reviewRoundId and s.esSmallGroupId = :group)"
                            + " order by r.roundNumber desc",
                    org.airahub.interophub.model.EsGuideReviewRound.class)
                    .setParameter("doc", guideDocumentId)
                    .setParameter("group", smallGroupId)
                    .setMaxResults(1)
                    .getResultList();
            if (rounds.isEmpty()) {
                return new KickoffFacts(document.getDocumentKey(), document.getEsTopicId(), null, null, 0, null);
            }
            org.airahub.interophub.model.EsGuideReviewRound round = rounds.get(0);
            Long reviewers = session.createQuery(
                    "select count(m.reviewMemberId) from EsGuideReviewMember m where m.reviewRoundId = :round",
                    Long.class).setParameter("round", round.getReviewRoundId()).uniqueResult();
            return new KickoffFacts(document.getDocumentKey(), document.getEsTopicId(), round.getRoundNumber(),
                    round.getState(), reviewers == null ? 0 : reviewers.intValue(), round.getReviewRoundId());
        }
    }

    /** The Topic Reference type a Small Group's own guide is written in (topic-reference-kit v0.31.0). */
    public static final String SMALL_GROUP_REFERENCE_TYPE = "small-group";

    /**
     * A guide document a Small Group can link to. {@code smallGroupType} is true
     * when the guide's newest build says it is a Small Group Topic Reference.
     */
    public record GuideChoice(Long guideDocumentId, String documentKey, String title, Long topicId,
            boolean smallGroupType, boolean groupOnly) {
        public GuideChoice(Long guideDocumentId, String documentKey, String title, Long topicId,
                boolean smallGroupType) {
            this(guideDocumentId, documentKey, title, topicId, smallGroupType, false);
        }
    }

    /** The active guide documents on these topics, Small Group guides first, then by title. */
    public static List<GuideChoice> guidesForTopics(Collection<Long> topicIds) {
        if (topicIds == null || topicIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<EsGuideDocument> documents = session.createQuery(
                    "from EsGuideDocument d where d.esTopicId in :topicIds and d.active = true order by d.title",
                    EsGuideDocument.class)
                    .setParameter("topicIds", topicIds)
                    .getResultList();
            List<GuideChoice> choices = new ArrayList<>();
            for (EsGuideDocument document : documents) {
                choices.add(choice(session, document));
            }
            choices.sort((a, b) -> Boolean.compare(b.smallGroupType(), a.smallGroupType()));
            return choices;
        }
    }

    /** One guide document, active or not, or empty when there is none with this id. */
    public static Optional<GuideChoice> guide(Long guideDocumentId) {
        if (guideDocumentId == null) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            EsGuideDocument document = session.get(EsGuideDocument.class, guideDocumentId);
            return document == null ? Optional.empty() : Optional.of(choice(session, document));
        }
    }

    /**
     * Whether this person reads a group-only guide as a Small Group member: an
     * active participant (matched by account, or by email for a member row not yet
     * tied to an account) or a manager of the initiative, of any Small Group that
     * links to the guide. A removed participant is not a reader.
     */
    public static boolean isGuideReader(Long guideDocumentId, Long userId, String emailNormalized) {
        if (guideDocumentId == null || userId == null) {
            return false;
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            Long participants = session.createQuery(
                    "select count(p.esSmallGroupParticipantId) from EsSmallGroup g, EsSmallGroupParticipant p,"
                            + " EsInitiativeMember m"
                            + " where g.guideDocumentId = :doc and p.esSmallGroupId = g.esSmallGroupId"
                            + " and p.participantStatus = :active"
                            + " and m.esInitiativeMemberId = p.esInitiativeMemberId"
                            + " and (m.userId = :userId or (m.userId is null and m.emailNormalized = :email))",
                    Long.class)
                    .setParameter("doc", guideDocumentId)
                    .setParameter("active", EsSmallGroupParticipant.Status.ACTIVE)
                    .setParameter("userId", userId)
                    .setParameter("email", emailNormalized == null ? "" : emailNormalized)
                    .uniqueResult();
            if (participants != null && participants > 0) {
                return true;
            }
            Long managers = session.createQuery(
                    "select count(r.esInitiativeManagerId) from EsSmallGroup g, EsInitiativeManager r"
                            + " where g.guideDocumentId = :doc and r.esInitiativeId = g.esInitiativeId"
                            + " and r.userId = :userId",
                    Long.class)
                    .setParameter("doc", guideDocumentId)
                    .setParameter("userId", userId)
                    .uniqueResult();
            return managers != null && managers > 0;
        }
    }

    private static GuideChoice choice(org.hibernate.Session session, EsGuideDocument document) {
        return new GuideChoice(document.getGuideDocumentId(), document.getDocumentKey(), document.getTitle(),
                document.getEsTopicId(), SMALL_GROUP_REFERENCE_TYPE.equals(referenceType(session, document)),
                "SMALL_GROUP".equals(document.getAudience()));
    }

    /** {@code document.referenceType} from the guide's newest readable build manifest, or null. */
    static String referenceType(org.hibernate.Session session, EsGuideDocument document) {
        List<EsGuideBuild> builds = session.createQuery(
                "from EsGuideBuild b where b.guideDocumentId = :id and b.manifestJson is not null"
                        + " order by b.receivedAt desc, b.guideBuildId desc",
                EsGuideBuild.class)
                .setParameter("id", document.getGuideDocumentId())
                .setMaxResults(1)
                .getResultList();
        return builds.isEmpty() ? null : referenceType(builds.get(0).getManifestJson());
    }

    static String referenceType(String manifestJson) {
        if (manifestJson == null || manifestJson.isBlank()) {
            return null;
        }
        try {
            JSONObject documentPart = new JSONObject(manifestJson).optJSONObject("document");
            String type = documentPart == null ? null : documentPart.optString("referenceType", null);
            return type == null || type.isBlank() ? null : type.trim();
        } catch (JSONException ex) {
            return null;
        }
    }

    /** An active Group-level participant of a Small Group, as an account or, before one is tied, an email. */
    public record GroupMember(Long smallGroupId, Long userId, String emailNormalized) {
    }

    /** The active Group-level participants of these Small Groups (not Reviewers). */
    public static List<GroupMember> activeGroupMembers(Collection<Long> smallGroupIds) {
        if (smallGroupIds == null || smallGroupIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<Object[]> rows = session.createQuery(
                    "select p.esSmallGroupId, m.userId, m.emailNormalized from EsSmallGroupParticipant p,"
                            + " EsInitiativeMember m where p.esSmallGroupId in (:ids)"
                            + " and p.participantStatus = :active and p.participationLevel = :group"
                            + " and m.esInitiativeMemberId = p.esInitiativeMemberId", Object[].class)
                    .setParameterList("ids", smallGroupIds)
                    .setParameter("active", EsSmallGroupParticipant.Status.ACTIVE)
                    .setParameter("group", EsSmallGroupParticipant.Level.GROUP)
                    .getResultList();
            List<GroupMember> members = new java.util.ArrayList<>();
            for (Object[] row : rows) {
                members.add(new GroupMember((Long) row[0], (Long) row[1], (String) row[2]));
            }
            return members;
        }
    }
}
