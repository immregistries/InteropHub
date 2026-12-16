package org.airahub.interophub.dao;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsMeeting;

public class EsMeetingDao extends GenericDao<EsMeeting, Long> {

    public EsMeetingDao() {
        super(EsMeeting.class);
    }

    public Optional<EsMeeting> findByMeetingKey(String meetingKey) {
        if (meetingKey == null || meetingKey.isBlank()) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.meetingKey = :key",
                    EsMeeting.class)
                    .setParameter("key", meetingKey.trim())
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    /**
     * Returns upcoming meetings with status PROPOSED or FINALIZED,
     * scheduled in the future, ordered by scheduledStart ascending.
     */
    public List<EsMeeting> findUpcoming(int limit) {
        int maxRows = limit > 0 ? limit : 25;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.status in (:statuses)"
                            + " and m.scheduledStart >= :now"
                            + " order by m.scheduledStart asc",
                    EsMeeting.class)
                    .setParameterList("statuses", List.of(
                            EsMeeting.MeetingStatus.PROPOSED,
                            EsMeeting.MeetingStatus.FINALIZED))
                    .setParameter("now", LocalDateTime.now())
                    .setMaxResults(maxRows)
                    .getResultList();
        }
    }

    public List<EsMeeting> findByStatus(EsMeeting.MeetingStatus status) {
        if (status == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.status = :status order by m.scheduledStart asc",
                    EsMeeting.class)
                    .setParameter("status", status)
                    .getResultList();
        }
    }

    public List<EsMeeting> findDueForClosure(LocalDateTime asOf) {
        if (asOf == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.status = :status and m.closeDueAt is not null"
                            + " and m.closeDueAt <= :asOf order by m.closeDueAt asc, m.esMeetingId asc",
                    EsMeeting.class)
                    .setParameter("status", EsMeeting.MeetingStatus.COMPLETED)
                    .setParameter("asOf", asOf)
                    .getResultList();
        }
    }

    /**
     * Returns every meeting that could still have an incomplete cadence action
     * (publish/finalize agenda, close meeting, publish notes) - i.e. everything
     * except the two terminal statuses where all four actions are moot, bounded
     * to meetings scheduled at or before {@code horizon}. The horizon keeps a
     * long-running recurring series (which may have draft instances scheduled
     * a year or more out) from flooding the "Upcoming" section of the action
     * queue with meetings nobody needs to think about yet, and keeps this query
     * from scanning the entire future calendar on every page load.
     * Used by MeetingActionQueueService as the candidate set before per-meeting
     * applicability/completion is derived.
     */
    public List<EsMeeting> findActionQueueCandidates(LocalDateTime horizon) {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.status not in (:terminal) and m.scheduledStart <= :horizon"
                            + " order by m.scheduledStart asc",
                    EsMeeting.class)
                    .setParameterList("terminal", List.of(
                            EsMeeting.MeetingStatus.CLOSED,
                            EsMeeting.MeetingStatus.CANCELLED))
                    .setParameter("horizon", horizon)
                    .getResultList();
        }
    }

    /**
     * Returns meetings whose scheduledStart falls within [start, end] inclusive,
     * ordered by scheduledStart ascending.
     */
    public List<EsMeeting> findBetween(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.scheduledStart >= :start"
                            + " and m.scheduledStart <= :end"
                            + " order by m.scheduledStart asc",
                    EsMeeting.class)
                    .setParameter("start", start)
                    .setParameter("end", end)
                    .getResultList();
        }
    }

    /**
     * Returns all meetings hosted in a given Topic Space, ordered by
     * scheduledStart ascending. Includes all statuses; callers filter by
     * visibility and status as needed.
     */
    public List<EsMeeting> findByTopicSpaceId(Long esTopicSpaceId) {
        if (esTopicSpaceId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.esTopicSpaceId = :spaceId"
                            + " order by m.scheduledStart asc",
                    EsMeeting.class)
                    .setParameter("spaceId", esTopicSpaceId)
                    .getResultList();
        }
    }

    /**
     * Cancels a meeting, recording the reason and timestamp.
     *
     * @return number of rows updated (0 or 1)
     */
    public int cancelMeeting(Long esMeetingId, String cancellationReason) {
        if (esMeetingId == null) {
            return 0;
        }
        org.hibernate.Transaction tx = null;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            tx = session.beginTransaction();
            int updated = session.createMutationQuery(
                    "update EsMeeting m set m.status = :status"
                            + ", m.cancelledAt = :now"
                            + ", m.cancellationReason = :reason"
                            + " where m.esMeetingId = :id"
                            + " and m.status != :cancelled")
                    .setParameter("status", EsMeeting.MeetingStatus.CANCELLED)
                    .setParameter("now", LocalDateTime.now())
                    .setParameter("reason", cancellationReason)
                    .setParameter("id", esMeetingId)
                    .setParameter("cancelled", EsMeeting.MeetingStatus.CANCELLED)
                    .executeUpdate();
            tx.commit();
            return updated;
        } catch (Exception ex) {
            if (tx != null) {
                tx.rollback();
            }
            throw ex;
        }
    }

    /**
     * Finalizes a meeting (transitions to FINALIZED status).
     *
     * @return number of rows updated (0 or 1)
     */
    public int finalizeMeeting(Long esMeetingId) {
        if (esMeetingId == null) {
            return 0;
        }
        org.hibernate.Transaction tx = null;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            tx = session.beginTransaction();
            int updated = session.createMutationQuery(
                    "update EsMeeting m set m.status = :status"
                            + ", m.finalizedAt = :now"
                            + " where m.esMeetingId = :id"
                            + " and m.status = :proposed")
                    .setParameter("status", EsMeeting.MeetingStatus.FINALIZED)
                    .setParameter("now", LocalDateTime.now())
                    .setParameter("id", esMeetingId)
                    .setParameter("proposed", EsMeeting.MeetingStatus.PROPOSED)
                    .executeUpdate();
            tx.commit();
            return updated;
        } catch (Exception ex) {
            if (tx != null) {
                tx.rollback();
            }
            throw ex;
        }
    }

    /**
     * Marks a meeting as completed.
     *
     * @return number of rows updated (0 or 1)
     */
    public int completeMeeting(Long esMeetingId) {
        if (esMeetingId == null) {
            return 0;
        }
        org.hibernate.Transaction tx = null;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            tx = session.beginTransaction();
            LocalDateTime now = LocalDateTime.now();
            // closeDueAt drives the 7-day note-editing lock (see MeetingLifecycleService.completeMeeting) -
            // must be set here too so meetings completed via this manual status transition get the same lock.
            int updated = session.createMutationQuery(
                    "update EsMeeting m set m.status = :status"
                            + ", m.completedAt = :now"
                            + ", m.closeDueAt = :closeDueAt"
                            + " where m.esMeetingId = :id"
                            + " and m.status = :finalized")
                    .setParameter("status", EsMeeting.MeetingStatus.COMPLETED)
                    .setParameter("now", now)
                    .setParameter("closeDueAt", now.plusDays(7))
                    .setParameter("id", esMeetingId)
                    .setParameter("finalized", EsMeeting.MeetingStatus.FINALIZED)
                    .executeUpdate();
            tx.commit();
            return updated;
        } catch (Exception ex) {
            if (tx != null) {
                tx.rollback();
            }
            throw ex;
        }
    }

    /**
     * Reverts a completed meeting back to FINALIZED status, clearing completedAt.
     * Preserves the original finalizedAt timestamp.
     *
     * @return number of rows updated (0 or 1)
     */
    public int uncompleteMeeting(Long esMeetingId) {
        if (esMeetingId == null) {
            return 0;
        }
        org.hibernate.Transaction tx = null;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            tx = session.beginTransaction();
            int updated = session.createMutationQuery(
                    "update EsMeeting m set m.status = :status"
                            + ", m.completedAt = null"
                            + " where m.esMeetingId = :id"
                            + " and m.status = :completed")
                    .setParameter("status", EsMeeting.MeetingStatus.FINALIZED)
                    .setParameter("id", esMeetingId)
                    .setParameter("completed", EsMeeting.MeetingStatus.COMPLETED)
                    .executeUpdate();
            tx.commit();
            return updated;
        } catch (Exception ex) {
            if (tx != null) {
                tx.rollback();
            }
            throw ex;
        }
    }

    /**
     * Returns all meetings for a given es_topic_meeting, ordered by scheduledStart
     * ascending.
     */
    public List<EsMeeting> findByEsTopicMeetingId(Long esTopicMeetingId) {
        if (esTopicMeetingId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.esTopicMeetingId = :id"
                            + " order by m.scheduledStart asc",
                    EsMeeting.class)
                    .setParameter("id", esTopicMeetingId)
                    .getResultList();
        }
    }

    /**
     * Returns all meetings for a given series, ordered by scheduledStart
     * descending (most recent first). All statuses are included.
     */
    public List<EsMeeting> findAllBySeriesDesc(Long esTopicMeetingId) {
        if (esTopicMeetingId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.esTopicMeetingId = :id"
                            + " order by m.scheduledStart desc",
                    EsMeeting.class)
                    .setParameter("id", esTopicMeetingId)
                    .getResultList();
        }
    }

    /**
     * Returns up to {@code limit} meetings in the same series (esTopicMeetingId)
     * excluding the specified meeting, with status FINALIZED, COMPLETED, or
     * CANCELLED, ordered by scheduledStart descending (most recent first).
     */
    public List<EsMeeting> findRecentPreviousByTopicMeeting(
            Long esTopicMeetingId, Long excludeMeetingId, int limit) {
        if (esTopicMeetingId == null) {
            return List.of();
        }
        long excludeId = excludeMeetingId != null ? excludeMeetingId : -1L;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.esTopicMeetingId = :tid"
                            + " and m.esMeetingId != :excludeId"
                            + " and m.status in (:statuses)"
                            + " order by m.scheduledStart desc",
                    EsMeeting.class)
                    .setParameter("tid", esTopicMeetingId)
                    .setParameter("excludeId", excludeId)
                    .setParameterList("statuses", List.of(
                            EsMeeting.MeetingStatus.FINALIZED,
                            EsMeeting.MeetingStatus.COMPLETED,
                            EsMeeting.MeetingStatus.CANCELLED))
                    .setMaxResults(limit > 0 ? limit : 12)
                    .getResultList();
        }
    }

    /**
     * Returns ALL meetings in the same series prior to the excluded meeting,
     * regardless of status (includes DRAFT and PROPOSED), ordered
     * most-recent-first.
     * Used for the agenda carry-forward / open-items logic.
     */
    public List<EsMeeting> findAllPreviousByTopicMeeting(Long esTopicMeetingId, Long excludeMeetingId) {
        if (esTopicMeetingId == null) {
            return List.of();
        }
        long excludeId = excludeMeetingId != null ? excludeMeetingId : -1L;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.esTopicMeetingId = :tid"
                            + " and m.esMeetingId != :excludeId"
                            + " order by m.scheduledStart desc",
                    EsMeeting.class)
                    .setParameter("tid", esTopicMeetingId)
                    .setParameter("excludeId", excludeId)
                    .getResultList();
        }
    }

    /**
     * Returns the most recent meeting for the given es_topic_meeting whose
     * scheduledStart is strictly before {@code before}, or empty if none exists.
     * Used to copy time-of-day and timezone when creating a new agenda stub.
     */
    public Optional<EsMeeting> findMostRecentPrevious(Long esTopicMeetingId, LocalDateTime before) {
        if (esTopicMeetingId == null || before == null) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsMeeting m where m.esTopicMeetingId = :id"
                            + " and m.scheduledStart < :before"
                            + " order by m.scheduledStart desc",
                    EsMeeting.class)
                    .setParameter("id", esTopicMeetingId)
                    .setParameter("before", before)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    /**
     * Saves a new or updated EsMeeting. Uses merge to handle both insert and
     * update.
     */
    public EsMeeting saveOrUpdate(EsMeeting meeting) {
        org.hibernate.Transaction tx = null;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            tx = session.beginTransaction();
            EsMeeting merged = session.merge(meeting);
            tx.commit();
            return merged;
        } catch (Exception ex) {
            if (tx != null) {
                tx.rollback();
            }
            throw ex;
        }
    }

    public long countBySpaceId(Long esTopicSpaceId) {
        if (esTopicSpaceId == null) {
            return 0L;
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            Long count = session.createQuery(
                    "select count(m) from EsMeeting m where m.esTopicSpaceId = :spaceId",
                    Long.class)
                    .setParameter("spaceId", esTopicSpaceId)
                    .getSingleResult();
            return count == null ? 0L : count;
        }
    }

    /** Meetings InteropHub sends the invites for, starting on or after {@code from}. */
    public List<EsMeeting> findInteropHubManagedFrom(LocalDateTime from) {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsMeeting m where m.calendarManagedBy = :interophub"
                    + " and m.scheduledStart >= :from order by m.scheduledStart asc", EsMeeting.class)
                    .setParameter("interophub", org.airahub.interophub.model.CalendarManagement.INTEROPHUB)
                    .setParameter("from", from)
                    .getResultList();
        }
    }

    public List<EsMeeting> findByIds(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsMeeting m where m.esMeetingId in (:ids)", EsMeeting.class)
                    .setParameterList("ids", ids)
                    .getResultList();
        }
    }
}
