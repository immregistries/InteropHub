package org.airahub.interophub.dao;

import java.util.Collection;
import java.util.List;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsMeetingCalendarInvite;

public class EsMeetingCalendarInviteDao extends GenericDao<EsMeetingCalendarInvite, Long> {

    public EsMeetingCalendarInviteDao() {
        super(EsMeetingCalendarInvite.class);
    }

    /** Every invite row for these meetings. */
    public List<EsMeetingCalendarInvite> findByMeetingIds(Collection<Long> meetingIds) {
        if (meetingIds == null || meetingIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsMeetingCalendarInvite i where i.esMeetingId in (:ids)",
                    EsMeetingCalendarInvite.class)
                    .setParameterList("ids", meetingIds)
                    .getResultList();
        }
    }

    /** One person's invite rows for these meetings. */
    public List<EsMeetingCalendarInvite> findByUserAndMeetingIds(Long userId, Collection<Long> meetingIds) {
        if (userId == null || meetingIds == null || meetingIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsMeetingCalendarInvite i where i.userId = :userId"
                    + " and i.esMeetingId in (:ids)", EsMeetingCalendarInvite.class)
                    .setParameter("userId", userId)
                    .setParameterList("ids", meetingIds)
                    .getResultList();
        }
    }

    /** The meetings that have at least one invite standing (state SENT). */
    public List<Long> findMeetingIdsWithSent() {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("select distinct i.esMeetingId from EsMeetingCalendarInvite i"
                    + " where i.state = :sent", Long.class)
                    .setParameter("sent", EsMeetingCalendarInvite.State.SENT)
                    .getResultList();
        }
    }

    /** How many people have this meeting on their calendar from InteropHub. */
    public long countSent(Long meetingId) {
        if (meetingId == null) {
            return 0;
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            Long count = session.createQuery("select count(i.esMeetingCalendarInviteId) from EsMeetingCalendarInvite i"
                    + " where i.esMeetingId = :meeting and i.state = :sent", Long.class)
                    .setParameter("meeting", meetingId)
                    .setParameter("sent", EsMeetingCalendarInvite.State.SENT)
                    .uniqueResult();
            return count == null ? 0 : count;
        }
    }
}
