package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicChangeDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsGuideReviewAnswer;
import org.airahub.interophub.model.EsGuideReviewMember;
import org.airahub.interophub.model.EsGuideReviewQuestion;
import org.airahub.interophub.model.EsGuideReviewRound;
import org.airahub.interophub.model.EsGuideReviewRoundSource;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.EsGuideReviewerOptOut;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicChange;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideRows.AuditRow;
import org.airahub.interophub.service.GuideRows.CommentRow;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.GuideRows.Person;
import org.airahub.interophub.service.GuideRows.TopicRow;
import org.airahub.interophub.service.ReviewRows.AnswerRow;
import org.airahub.interophub.service.ReviewRows.MemberRow;
import org.airahub.interophub.service.ReviewRows.Option;
import org.airahub.interophub.service.ReviewRows.QuestionRow;
import org.airahub.interophub.service.ReviewRows.GroupPerson;
import org.airahub.interophub.service.ReviewRows.RoundRow;
import org.airahub.interophub.service.ReviewRows.SmallGroupRow;
import org.airahub.interophub.service.ReviewRows.SourceRow;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.json.JSONArray;
import org.json.JSONObject;

/** MySQL storage for {@link GuideReviewService}. Comments go through {@link HibernateGuideCommentStore}. */
final class HibernateGuideReviewStore implements GuideReviewService.Store {
    private static final List<String> ACTIVE = List.of(ReviewRows.OPEN, ReviewRows.PAST_DUE);

    private final HibernateGuideCommentStore comments = new HibernateGuideCommentStore();
    private final EsTopicDao topicDao = new EsTopicDao();
    private final EsTopicSpaceDao spaceDao = new EsTopicSpaceDao();
    private final EsTopicChangeDao changeDao = new EsTopicChangeDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final UserDao userDao = new UserDao();
    private final TopicSpaceAccessService accessService = new TopicSpaceAccessService();

    @Override
    public DocumentRow documentByKey(String key) {
        return comments.documentByKey(key);
    }

    @Override
    public DocumentRow documentById(long id) {
        return comments.documentById(id);
    }

    @Override
    public TopicRow topic(long topicId) {
        return comments.topic(topicId);
    }

    @Override
    public boolean canView(User user, TopicRow topic) {
        return comments.canView(user, topic);
    }

    @Override
    public boolean canEdit(User user, TopicRow topic) {
        return comments.canEdit(user, topic);
    }

    @Override
    public boolean inAudience(User user, DocumentRow document) {
        return comments.inAudience(user, document);
    }

    @Override
    public boolean canAdministerSpace(User user, TopicRow topic) {
        EsTopic entity = topicDao.findById(topic.id).orElse(null);
        return entity != null && accessService.canAdministerSpace(user, entity.getEsTopicSpaceId());
    }

    @Override
    public User user(long userId) {
        return userDao.findById(userId).filter(user -> user.getStatus() != User.UserStatus.DELETED).orElse(null);
    }

    @Override
    public User accountByEmail(String email) {
        String normalized = EsNormalizer.normalizeEmail(email);
        if (normalized == null) {
            return null;
        }
        return userDao.findByEmailNormalized(normalized)
                .filter(user -> user.getStatus() != User.UserStatus.DELETED).orElse(null);
    }

    @Override
    public User createAccount(String email) {
        return new PersonPickerService().findOrCreateAccount(email, null, null, null);
    }

    @Override
    public void grantSpaceAccess(TopicRow topic, User person, User actor) {
        EsTopic entity = topicDao.findById(topic.id).orElse(null);
        EsTopicSpace space = entity == null || entity.getEsTopicSpaceId() == null
                ? null : spaceDao.findById(entity.getEsTopicSpaceId()).orElse(null);
        if (space != null) {
            new PersonPickerService().grantSpaceMembership(space, person, actor);
        }
    }

    @Override
    public void follow(TopicRow topic, User person) {
        String normalized = EsNormalizer.normalizeEmail(person.getEmail());
        Optional<EsSubscription> existing = subscriptionDao.findByUserOrEmailAndTopic(person.getUserId(), normalized,
                topic.id);
        if (existing.isPresent() && existing.get().getStatus() != EsSubscription.SubscriptionStatus.UNSUBSCRIBED) {
            return;
        }
        new TopicFollowerManagementService().addManagedFollower(topic.id, person.getEmail(), person.getFirstName(),
                person.getLastName(), person.getOrganization(), "Accepted a Topic Reference review round",
                person.getUserId(), false);
    }

    @Override
    public Map<Long, Person> people(Collection<Long> userIds) {
        Map<Long, Person> people = new LinkedHashMap<>();
        List<Long> ids = userIds.stream().filter(id -> id != null && id > 0).distinct().toList();
        if (ids.isEmpty()) {
            return people;
        }
        for (User user : userDao.findByIds(ids)) {
            String name = user.getFullName();
            if (name == null || name.isBlank()) {
                name = user.getEmail();
            }
            people.put(user.getUserId(), new Person(user.getUserId(), name, user.getOrganization()));
        }
        return people;
    }

    @Override
    public GuideLabels.Facts labelFacts(long documentId) {
        return comments.labelFacts(documentId);
    }

    @Override
    public String publicBaseUrl() {
        return comments.publicBaseUrl();
    }

    @Override
    public List<CommentRow> comments(long documentId) {
        return comments.comments(documentId);
    }

    @Override
    public void insertComment(CommentRow row, List<AuditRow> audits) {
        comments.insertComment(row, null, audits);
    }

    @Override
    public void updateComment(CommentRow row, List<AuditRow> audits) {
        comments.updateComment(row, null, audits);
    }

    @Override
    public List<RoundRow> rounds(long documentId) {
        try (Session session = open()) {
            return session.createQuery("from EsGuideReviewRound r where r.guideDocumentId = :id order by r.roundNumber",
                    EsGuideReviewRound.class).setParameter("id", documentId).getResultList().stream()
                    .map(HibernateGuideReviewStore::toRound).toList();
        }
    }

    @Override
    public RoundRow round(long roundId) {
        try (Session session = open()) {
            EsGuideReviewRound entity = session.get(EsGuideReviewRound.class, roundId);
            return entity == null ? null : toRound(entity);
        }
    }

    @Override
    public List<RoundRow> roundsInStates(Collection<String> states) {
        try (Session session = open()) {
            return session.createQuery("from EsGuideReviewRound r where r.state in :states order by r.reviewRoundId",
                    EsGuideReviewRound.class).setParameterList("states", states).getResultList().stream()
                    .map(HibernateGuideReviewStore::toRound).toList();
        }
    }

    @Override
    public List<Long> activeRoundIdsForMember(long userId) {
        try (Session session = open()) {
            return session.createQuery("select r.reviewRoundId from EsGuideReviewRound r, EsGuideReviewMember m"
                    + " where m.reviewRoundId = r.reviewRoundId and m.userId = :user and r.state in :states",
                    Long.class).setParameter("user", userId).setParameterList("states", ACTIVE).getResultList();
        }
    }

    @Override
    public List<Long> activeRoundIdsForAuthor(long userId) {
        try (Session session = open()) {
            return session.createQuery("select r.reviewRoundId from EsGuideReviewRound r"
                    + " where r.roundAuthorUserId = :user and r.state in :states", Long.class)
                    .setParameter("user", userId).setParameterList("states", ACTIVE).getResultList();
        }
    }

    @Override
    public List<Long> roundIdsForMember(long userId) {
        try (Session session = open()) {
            return session.createQuery("select m.reviewRoundId from EsGuideReviewMember m where m.userId = :user",
                    Long.class).setParameter("user", userId).getResultList();
        }
    }

    @Override
    public List<Long> championIds(long topicId) {
        return subscriptionDao.findChampionsByTopicId(topicId).stream().map(EsSubscription::getUserId)
                .filter(id -> id != null).distinct().toList();
    }

    @Override
    public List<MemberRow> members(long roundId) {
        try (Session session = open()) {
            return session.createQuery("from EsGuideReviewMember m where m.reviewRoundId = :id"
                    + " order by m.reviewMemberId", EsGuideReviewMember.class).setParameter("id", roundId)
                    .getResultList().stream().map(HibernateGuideReviewStore::toMember).toList();
        }
    }

    @Override
    public List<QuestionRow> questions(long roundId) {
        try (Session session = open()) {
            return session.createQuery("from EsGuideReviewQuestion q where q.reviewRoundId = :id"
                    + " order by q.createdAt, q.reviewQuestionId", EsGuideReviewQuestion.class)
                    .setParameter("id", roundId).getResultList().stream()
                    .map(HibernateGuideReviewStore::toQuestion).toList();
        }
    }

    @Override
    public List<AnswerRow> answers(long roundId) {
        try (Session session = open()) {
            return session.createQuery("select a from EsGuideReviewAnswer a, EsGuideReviewQuestion q"
                    + " where a.reviewQuestionId = q.reviewQuestionId and q.reviewRoundId = :id"
                    + " order by a.createdAt, a.reviewAnswerId", EsGuideReviewAnswer.class)
                    .setParameter("id", roundId).getResultList().stream()
                    .map(HibernateGuideReviewStore::toAnswer).toList();
        }
    }

    @Override
    public Map<Long, LocalDateTime> optOuts(long topicId) {
        try (Session session = open()) {
            Map<Long, LocalDateTime> optOuts = new LinkedHashMap<>();
            for (EsGuideReviewerOptOut row : session.createQuery(
                    "from EsGuideReviewerOptOut o where o.esTopicId = :id", EsGuideReviewerOptOut.class)
                    .setParameter("id", topicId).getResultList()) {
                optOuts.put(row.getUserId(), row.getOptedOutAt());
            }
            return optOuts;
        }
    }

    @Override
    public void setOptOut(long userId, long topicId, LocalDateTime at) {
        inTransaction(session -> {
            boolean exists = !session.createQuery("from EsGuideReviewerOptOut o where o.userId = :user"
                    + " and o.esTopicId = :topic", EsGuideReviewerOptOut.class)
                    .setParameter("user", userId).setParameter("topic", topicId).getResultList().isEmpty();
            if (!exists) {
                EsGuideReviewerOptOut row = new EsGuideReviewerOptOut();
                row.setUserId(userId);
                row.setEsTopicId(topicId);
                row.setOptedOutAt(at);
                session.persist(row);
            }
        });
    }

    @Override
    public void clearOptOut(long userId, long topicId) {
        inTransaction(session -> session.createMutationQuery("delete from EsGuideReviewerOptOut o"
                + " where o.userId = :user and o.esTopicId = :topic")
                .setParameter("user", userId).setParameter("topic", topicId).executeUpdate());
    }

    @Override
    public void saveRound(RoundRow round, List<RoundRow> others, List<MemberRow> members, List<Long> removedMemberIds,
            List<QuestionRow> questions, GuideReviewService.Change change) {
        inTransaction(session -> {
            for (RoundRow other : others) {
                writeRound(session, other);
            }
            writeRound(session, round);
            for (Long memberId : removedMemberIds) {
                EsGuideReviewMember entity = session.get(EsGuideReviewMember.class, memberId);
                if (entity != null) {
                    session.remove(entity);
                }
            }
            for (MemberRow member : members) {
                member.roundId = round.id;
                writeMember(session, member);
            }
            for (QuestionRow question : questions) {
                question.roundId = round.id;
                writeQuestion(session, question);
            }
            writeChange(session, change);
        });
    }

    @Override
    public void saveMembers(List<MemberRow> members) {
        inTransaction(session -> {
            for (MemberRow member : members) {
                writeMember(session, member);
            }
        });
    }

    @Override
    public void saveQuestion(QuestionRow question, GuideReviewService.Change change) {
        inTransaction(session -> {
            writeQuestion(session, question);
            writeChange(session, change);
        });
    }

    @Override
    public void saveAnswer(AnswerRow answer, QuestionRow question) {
        inTransaction(session -> {
            EsGuideReviewAnswer entity = answer.id == null ? new EsGuideReviewAnswer()
                    : session.get(EsGuideReviewAnswer.class, answer.id);
            entity.setReviewQuestionId(answer.questionId);
            entity.setUserId(answer.userId);
            entity.setChoiceKeys(answer.choices.isEmpty() ? null : String.join(",", answer.choices));
            entity.setOtherText(answer.otherText);
            entity.setAnswerText(answer.text);
            entity.setNote(answer.note);
            entity.setCreatedAt(answer.createdAt);
            entity.setUpdatedAt(answer.updatedAt);
            if (answer.id == null) {
                session.persist(entity);
                session.flush();
                answer.id = entity.getReviewAnswerId();
            }
            touchQuestion(session, question);
        });
    }

    @Override
    public void deleteAnswer(AnswerRow answer, QuestionRow question) {
        inTransaction(session -> {
            EsGuideReviewAnswer entity = session.get(EsGuideReviewAnswer.class, answer.id);
            if (entity != null) {
                session.remove(entity);
            }
            touchQuestion(session, question);
        });
    }

    private static void touchQuestion(Session session, QuestionRow question) {
        EsGuideReviewQuestion entity = session.get(EsGuideReviewQuestion.class, question.id);
        if (entity != null) {
            entity.setLockedAt(question.lockedAt);
            entity.setUpdatedAt(question.updatedAt);
        }
    }

    private static void writeRound(Session session, RoundRow row) {
        EsGuideReviewRound entity = row.id == null ? new EsGuideReviewRound() : session.get(EsGuideReviewRound.class, row.id);
        if (entity == null) {
            throw GuideApiException.notFound("That review round was not found.");
        }
        entity.setGuideDocumentId(row.documentId);
        entity.setRoundNumber(row.number);
        entity.setLabel(row.label);
        entity.setState(row.state);
        entity.setRoundAuthorUserId(row.authorUserId);
        entity.setFocusNote(row.focus);
        entity.setStartsAt(row.startsAt);
        entity.setRemindAt(row.remindAt);
        entity.setClosesAt(row.closesAt);
        entity.setConfirmMode(row.confirmMode);
        entity.setOpenedAt(row.openedAt);
        entity.setReminderSentAt(row.reminderSentAt);
        entity.setSummarySentAt(row.summarySentAt);
        entity.setDigestSentAt(row.digestSentAt);
        entity.setSupersededAt(row.supersededAt);
        entity.setCancelledAt(row.cancelledAt);
        entity.setCancelledByUserId(row.cancelledByUserId);
        entity.setCreatedByUserId(row.createdByUserId);
        entity.setCreatedAt(row.createdAt);
        entity.setUpdatedByUserId(row.updatedByUserId);
        entity.setUpdatedAt(row.updatedAt);
        if (row.id == null) {
            session.persist(entity);
            session.flush();
            row.id = entity.getReviewRoundId();
        }
    }

    private static void writeMember(Session session, MemberRow row) {
        EsGuideReviewMember entity = row.id == null ? new EsGuideReviewMember()
                : session.get(EsGuideReviewMember.class, row.id);
        if (entity == null) {
            return;
        }
        entity.setReviewRoundId(row.roundId);
        entity.setUserId(row.userId);
        entity.setAddedByUserId(row.addedByUserId);
        entity.setCarriedFromMemberId(row.carriedFromMemberId);
        entity.setNeedsConfirmation(row.needsConfirmation);
        entity.setInvitedAt(row.invitedAt);
        entity.setConfirmedAt(row.confirmedAt);
        entity.setDeclinedRoundAt(row.declinedRoundAt);
        entity.setRespondedAt(row.respondedAt);
        entity.setCompletedAt(row.completedAt);
        entity.setRequiredNoticeSentAt(row.requiredNoticeSentAt);
        entity.setRequiredNoticePending(row.requiredNoticePending);
        entity.setCreatedAt(row.createdAt);
        entity.setUpdatedAt(row.updatedAt);
        if (row.id == null) {
            session.persist(entity);
            session.flush();
            row.id = entity.getReviewMemberId();
        }
    }

    private static void writeQuestion(Session session, QuestionRow row) {
        EsGuideReviewQuestion entity = row.id == null ? new EsGuideReviewQuestion()
                : session.get(EsGuideReviewQuestion.class, row.id);
        if (entity == null) {
            throw GuideApiException.notFound("That question was not found.");
        }
        entity.setReviewRoundId(row.roundId);
        entity.setAnchorId(row.anchor);
        entity.setBlockIndex(row.blockIndex);
        entity.setBlockSnippet(row.snippet);
        entity.setQuestionText(row.text);
        entity.setAnswerType(row.type);
        entity.setOptionsJson(optionsJson(row.options));
        entity.setAllowOther(row.allowOther);
        entity.setIsRequired(row.required);
        entity.setState(row.state);
        entity.setLockedAt(row.lockedAt);
        entity.setResolutionNote(row.resolutionNote);
        entity.setResolvedByUserId(row.resolvedByUserId);
        entity.setResolvedAt(row.resolvedAt);
        entity.setWithdrawnByUserId(row.withdrawnByUserId);
        entity.setWithdrawnAt(row.withdrawnAt);
        entity.setCopiedFromQuestionId(row.copiedFromQuestionId);
        entity.setCreatedByUserId(row.createdByUserId);
        entity.setCreatedAt(row.createdAt);
        entity.setUpdatedByUserId(row.updatedByUserId);
        entity.setUpdatedAt(row.updatedAt);
        if (row.id == null) {
            session.persist(entity);
            session.flush();
            row.id = entity.getReviewQuestionId();
        }
    }

    private void writeChange(Session session, GuideReviewService.Change change) {
        if (change == null) {
            return;
        }
        EsTopicChange row = new EsTopicChange();
        row.setEsTopicId(change.topicId());
        row.setChangedByUserId(change.userId());
        row.setChangedAt(LocalDateTime.now());
        row.setSource(change.source());
        row.setChangeType("GUIDE");
        row.setChangesJson(change.json().toString());
        row.setAppUserTokenId(change.tokenId());
        changeDao.save(session, row);
    }

    static RoundRow toRound(EsGuideReviewRound entity) {
        RoundRow row = new RoundRow();
        row.id = entity.getReviewRoundId();
        row.documentId = entity.getGuideDocumentId();
        row.number = entity.getRoundNumber();
        row.label = entity.getLabel();
        row.state = entity.getState();
        row.authorUserId = entity.getRoundAuthorUserId();
        row.focus = entity.getFocusNote();
        row.startsAt = entity.getStartsAt();
        row.remindAt = entity.getRemindAt();
        row.closesAt = entity.getClosesAt();
        row.confirmMode = entity.getConfirmMode();
        row.openedAt = entity.getOpenedAt();
        row.reminderSentAt = entity.getReminderSentAt();
        row.summarySentAt = entity.getSummarySentAt();
        row.digestSentAt = entity.getDigestSentAt();
        row.supersededAt = entity.getSupersededAt();
        row.cancelledAt = entity.getCancelledAt();
        row.cancelledByUserId = entity.getCancelledByUserId();
        row.createdByUserId = entity.getCreatedByUserId();
        row.createdAt = entity.getCreatedAt();
        row.updatedByUserId = entity.getUpdatedByUserId();
        row.updatedAt = entity.getUpdatedAt();
        return row;
    }

    private static MemberRow toMember(EsGuideReviewMember entity) {
        MemberRow row = new MemberRow();
        row.id = entity.getReviewMemberId();
        row.roundId = entity.getReviewRoundId();
        row.userId = entity.getUserId();
        row.addedByUserId = entity.getAddedByUserId();
        row.carriedFromMemberId = entity.getCarriedFromMemberId();
        row.needsConfirmation = Boolean.TRUE.equals(entity.getNeedsConfirmation());
        row.invitedAt = entity.getInvitedAt();
        row.confirmedAt = entity.getConfirmedAt();
        row.declinedRoundAt = entity.getDeclinedRoundAt();
        row.respondedAt = entity.getRespondedAt();
        row.completedAt = entity.getCompletedAt();
        row.requiredNoticeSentAt = entity.getRequiredNoticeSentAt();
        row.requiredNoticePending = Boolean.TRUE.equals(entity.getRequiredNoticePending());
        row.createdAt = entity.getCreatedAt();
        row.updatedAt = entity.getUpdatedAt();
        return row;
    }

    private static QuestionRow toQuestion(EsGuideReviewQuestion entity) {
        QuestionRow row = new QuestionRow();
        row.id = entity.getReviewQuestionId();
        row.roundId = entity.getReviewRoundId();
        row.anchor = entity.getAnchorId();
        row.blockIndex = entity.getBlockIndex();
        row.snippet = entity.getBlockSnippet();
        row.text = entity.getQuestionText();
        row.type = entity.getAnswerType();
        row.options = options(entity.getOptionsJson());
        row.allowOther = Boolean.TRUE.equals(entity.getAllowOther());
        row.required = Boolean.TRUE.equals(entity.getIsRequired());
        row.state = entity.getState();
        row.lockedAt = entity.getLockedAt();
        row.resolutionNote = entity.getResolutionNote();
        row.resolvedByUserId = entity.getResolvedByUserId();
        row.resolvedAt = entity.getResolvedAt();
        row.withdrawnByUserId = entity.getWithdrawnByUserId();
        row.withdrawnAt = entity.getWithdrawnAt();
        row.copiedFromQuestionId = entity.getCopiedFromQuestionId();
        row.createdByUserId = entity.getCreatedByUserId();
        row.createdAt = entity.getCreatedAt();
        row.updatedByUserId = entity.getUpdatedByUserId();
        row.updatedAt = entity.getUpdatedAt();
        return row;
    }

    private static AnswerRow toAnswer(EsGuideReviewAnswer entity) {
        AnswerRow row = new AnswerRow();
        row.id = entity.getReviewAnswerId();
        row.questionId = entity.getReviewQuestionId();
        row.userId = entity.getUserId();
        row.choices = entity.getChoiceKeys() == null || entity.getChoiceKeys().isBlank()
                ? new ArrayList<>() : new ArrayList<>(Arrays.asList(entity.getChoiceKeys().split(",")));
        row.otherText = entity.getOtherText();
        row.text = entity.getAnswerText();
        row.note = entity.getNote();
        row.createdAt = entity.getCreatedAt();
        row.updatedAt = entity.getUpdatedAt();
        return row;
    }

    private static String optionsJson(List<Option> options) {
        if (options == null || options.isEmpty()) {
            return null;
        }
        JSONArray array = new JSONArray();
        for (Option option : options) {
            array.put(new JSONObject().put("key", option.key()).put("text", option.text()));
        }
        return array.toString();
    }

    private static List<Option> options(String json) {
        List<Option> options = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return options;
        }
        JSONArray array = new JSONArray(json);
        for (int i = 0; i < array.length(); i++) {
            JSONObject option = array.getJSONObject(i);
            options.add(new Option(option.getString("key"), option.getString("text")));
        }
        return options;
    }

    private interface Work {
        void run(Session session);
    }

    private static void inTransaction(Work work) {
        Transaction transaction = null;
        try (Session session = open()) {
            transaction = session.beginTransaction();
            work.run(session);
            transaction.commit();
        } catch (RuntimeException ex) {
            if (transaction != null) {
                try {
                    transaction.rollback();
                } catch (RuntimeException ignored) {
                    // The original failure is the one to report.
                }
            }
            throw ex;
        }
    }

    // ------------------------------------------------------------------
    // Small Group audiences (Small Group design, Section 6)
    // ------------------------------------------------------------------

    @Override
    public List<SmallGroupRow> smallGroupChoices(User caller, TopicRow topic, long documentId) {
        if (caller == null || caller.getUserId() == null) {
            return List.of();
        }
        boolean admin = new AuthFlowService().isAdminUser(caller);
        try (Session session = open()) {
            List<EsSmallGroup> groups;
            if (admin) {
                groups = session.createQuery("from EsSmallGroup g where g.status <> :cancelled", EsSmallGroup.class)
                        .setParameter("cancelled", EsSmallGroup.Status.CANCELLED).getResultList();
            } else {
                // Initiatives the caller manages, plus groups on this topic or linked to this guide.
                groups = session.createQuery("from EsSmallGroup g where g.status <> :cancelled and ("
                        + " g.esInitiativeId in (select r.esInitiativeId from EsInitiativeManager r"
                        + " where r.userId = :user)"
                        + " or g.esTopicId = :topic or g.guideDocumentId = :doc)", EsSmallGroup.class)
                        .setParameter("cancelled", EsSmallGroup.Status.CANCELLED)
                        .setParameter("user", caller.getUserId())
                        .setParameter("topic", topic == null ? -1L : topic.id)
                        .setParameter("doc", documentId)
                        .getResultList();
            }
            if (groups.isEmpty()) {
                return List.of();
            }
            return rows(session, groups);
        }
    }

    @Override
    public SmallGroupRow smallGroup(long smallGroupId) {
        try (Session session = open()) {
            EsSmallGroup group = session.get(EsSmallGroup.class, smallGroupId);
            if (group == null) {
                return null;
            }
            List<SmallGroupRow> rows = rows(session, List.of(group));
            return rows.isEmpty() ? null : rows.get(0);
        }
    }

    @Override
    public List<SourceRow> sourcesForGroup(long smallGroupId) {
        try (Session session = open()) {
            List<SourceRow> sources = new ArrayList<>();
            for (EsGuideReviewRoundSource entity : session.createQuery(
                    "from EsGuideReviewRoundSource s where s.esSmallGroupId = :group order by s.reviewRoundSourceId",
                    EsGuideReviewRoundSource.class).setParameter("group", smallGroupId).getResultList()) {
                sources.add(toSource(entity));
            }
            return sources;
        }
    }

    private static SourceRow toSource(EsGuideReviewRoundSource entity) {
        SourceRow row = new SourceRow();
        row.id = entity.getReviewRoundSourceId();
        row.roundId = entity.getReviewRoundId();
        row.smallGroupId = entity.getEsSmallGroupId();
        row.level = entity.getParticipationLevel();
        row.addedByUserId = entity.getAddedByUserId();
        row.createdAt = entity.getCreatedAt();
        return row;
    }

    /** The groups with their initiative names and active participants, sorted by initiative then name. */
    private static List<SmallGroupRow> rows(Session session, List<EsSmallGroup> groups) {
        List<Long> groupIds = groups.stream().map(EsSmallGroup::getEsSmallGroupId).toList();
        Map<Long, String> initiatives = new LinkedHashMap<>();
        for (EsInitiative initiative : session.createQuery("from EsInitiative i where i.esInitiativeId in :ids",
                EsInitiative.class)
                .setParameterList("ids", groups.stream().map(EsSmallGroup::getEsInitiativeId).distinct().toList())
                .getResultList()) {
            initiatives.put(initiative.getEsInitiativeId(), initiative.getInitiativeName());
        }
        Map<Long, List<GroupPerson>> people = new LinkedHashMap<>();
        List<Object[]> rows = session.createQuery("select p, m from EsSmallGroupParticipant p,"
                + " EsInitiativeMember m where p.esSmallGroupId in :ids and p.participantStatus = :active"
                + " and m.esInitiativeMemberId = p.esInitiativeMemberId"
                + " order by p.esSmallGroupParticipantId", Object[].class)
                .setParameterList("ids", groupIds)
                .setParameter("active", EsSmallGroupParticipant.Status.ACTIVE)
                .getResultList();
        for (Object[] row : rows) {
            EsSmallGroupParticipant participant = (EsSmallGroupParticipant) row[0];
            EsInitiativeMember member = (EsInitiativeMember) row[1];
            String level = participant.getParticipationLevel() == null ? ReviewRows.LEVEL_GROUP
                    : participant.getParticipationLevel().name();
            people.computeIfAbsent(participant.getEsSmallGroupId(), key -> new ArrayList<>())
                    .add(new GroupPerson(member.getUserId(), member.getEmail(), level));
        }
        List<SmallGroupRow> choices = new ArrayList<>();
        for (EsSmallGroup group : groups) {
            choices.add(new SmallGroupRow(group.getEsSmallGroupId(), group.getSmallGroupName(),
                    initiatives.getOrDefault(group.getEsInitiativeId(), ""),
                    group.getStatus() == null ? "" : group.getStatus().name(),
                    people.getOrDefault(group.getEsSmallGroupId(), List.of())));
        }
        choices.sort((a, b) -> {
            int byInitiative = a.initiativeName().compareToIgnoreCase(b.initiativeName());
            return byInitiative != 0 ? byInitiative : a.name().compareToIgnoreCase(b.name());
        });
        return choices;
    }

    @Override
    public List<SourceRow> sources(long roundId) {
        try (Session session = open()) {
            List<SourceRow> sources = new ArrayList<>();
            for (EsGuideReviewRoundSource entity : session.createQuery(
                    "from EsGuideReviewRoundSource s where s.reviewRoundId = :round order by s.reviewRoundSourceId",
                    EsGuideReviewRoundSource.class).setParameter("round", roundId).getResultList()) {
                sources.add(toSource(entity));
            }
            return sources;
        }
    }

    @Override
    public Map<Long, String> smallGroupNames(Collection<Long> smallGroupIds) {
        if (smallGroupIds == null || smallGroupIds.isEmpty()) {
            return Map.of();
        }
        try (Session session = open()) {
            Map<Long, String> names = new LinkedHashMap<>();
            for (EsSmallGroup group : session.createQuery("from EsSmallGroup g where g.esSmallGroupId in :ids",
                    EsSmallGroup.class).setParameterList("ids", smallGroupIds).getResultList()) {
                names.put(group.getEsSmallGroupId(), group.getSmallGroupName());
            }
            return names;
        }
    }

    @Override
    public void saveSources(List<SourceRow> sources) {
        if (sources.isEmpty()) {
            return;
        }
        inTransaction(session -> {
            for (SourceRow row : sources) {
                EsGuideReviewRoundSource entity = new EsGuideReviewRoundSource();
                entity.setReviewRoundId(row.roundId);
                entity.setEsSmallGroupId(row.smallGroupId);
                entity.setParticipationLevel(row.level);
                entity.setAddedByUserId(row.addedByUserId);
                entity.setCreatedAt(row.createdAt);
                session.persist(entity);
                row.id = entity.getReviewRoundSourceId();
            }
        });
    }

    private static Session open() {
        return HibernateUtil.getSessionFactory().openSession();
    }
}
