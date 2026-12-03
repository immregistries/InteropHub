package org.airahub.interophub.dao;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.UserActionState;

public class UserActionStateDao extends GenericDao<UserActionState, Long> {

    public UserActionStateDao() {
        super(UserActionState.class);
    }

    /**
     * Batch-fetches a user's state rows for the given keys of one source, so a
     * queue render does one query per source instead of one per action.
     */
    public List<UserActionState> findByUserAndKeys(Long userId, String source, List<String> sourceKeys) {
        if (userId == null || source == null || sourceKeys == null || sourceKeys.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from UserActionState s where s.userId = :userId and s.source = :source"
                            + " and s.sourceKey in (:keys)",
                    UserActionState.class)
                    .setParameter("userId", userId)
                    .setParameter("source", source)
                    .setParameterList("keys", sourceKeys)
                    .getResultList();
        }
    }

    public Optional<UserActionState> findOne(Long userId, String source, String sourceKey) {
        if (userId == null || source == null || sourceKey == null) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from UserActionState s where s.userId = :userId"
                            + " and s.source = :source and s.sourceKey = :sourceKey",
                    UserActionState.class)
                    .setParameter("userId", userId)
                    .setParameter("source", source)
                    .setParameter("sourceKey", sourceKey)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    /** Marks the action read, creating the row if it doesn't exist yet. */
    public void markRead(Long userId, String source, String sourceKey, LocalDateTime readAt) {
        UserActionState state = findOne(userId, source, sourceKey).orElseGet(() -> newState(userId, source, sourceKey));
        state.setReadAt(readAt);
        save(state);
    }

    /** Snoozes the action until the given instant (null to unsnooze), creating the row if it doesn't exist yet. */
    public void snoozeUntil(Long userId, String source, String sourceKey, LocalDateTime snoozedUntil) {
        UserActionState state = findOne(userId, source, sourceKey).orElseGet(() -> newState(userId, source, sourceKey));
        state.setSnoozedUntil(snoozedUntil);
        save(state);
    }

    private UserActionState newState(Long userId, String source, String sourceKey) {
        UserActionState state = new UserActionState();
        state.setUserId(userId);
        state.setSource(source);
        state.setSourceKey(sourceKey);
        return state;
    }
}
