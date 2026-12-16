package org.airahub.interophub.dao;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsMeetingAvailability;

public class EsMeetingAvailabilityDao extends GenericDao<EsMeetingAvailability, Long> {

    public EsMeetingAvailabilityDao() {
        super(EsMeetingAvailability.class);
    }

    public Optional<EsMeetingAvailability> findByMeetingAndUser(Long meetingId, Long userId) {
        if (meetingId == null || userId == null) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeetingAvailability a where a.esMeetingId = :meetingId and a.userId = :userId",
                    EsMeetingAvailability.class)
                    .setParameter("meetingId", meetingId)
                    .setParameter("userId", userId)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    /** Every answer for these meetings, by anyone. */
    public List<EsMeetingAvailability> findByMeetingIds(Collection<Long> meetingIds) {
        if (meetingIds == null || meetingIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsMeetingAvailability a where a.esMeetingId in (:ids)",
                    EsMeetingAvailability.class)
                    .setParameterList("ids", meetingIds)
                    .getResultList();
        }
    }

    /** One person's answers for these meetings. */
    public List<EsMeetingAvailability> findByUserAndMeetingIds(Long userId, Collection<Long> meetingIds) {
        if (userId == null || meetingIds == null || meetingIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeetingAvailability a where a.userId = :userId and a.esMeetingId in (:ids)",
                    EsMeetingAvailability.class)
                    .setParameter("userId", userId)
                    .setParameterList("ids", meetingIds)
                    .getResultList();
        }
    }
}
