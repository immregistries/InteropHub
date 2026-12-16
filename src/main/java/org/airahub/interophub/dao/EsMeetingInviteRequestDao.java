package org.airahub.interophub.dao;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsMeetingInviteRequest;

public class EsMeetingInviteRequestDao extends GenericDao<EsMeetingInviteRequest, Long> {

    public EsMeetingInviteRequestDao() {
        super(EsMeetingInviteRequest.class);
    }

    public Optional<EsMeetingInviteRequest> findBySeriesAndUser(Long seriesId, Long userId) {
        if (seriesId == null || userId == null) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsMeetingInviteRequest r where r.esTopicMeetingId = :series"
                    + " and r.userId = :userId", EsMeetingInviteRequest.class)
                    .setParameter("series", seriesId)
                    .setParameter("userId", userId)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    /** The requests still standing for these series. */
    public List<EsMeetingInviteRequest> findActiveBySeriesIds(Collection<Long> seriesIds) {
        if (seriesIds == null || seriesIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsMeetingInviteRequest r where r.esTopicMeetingId in (:ids)"
                    + " and r.withdrawnAt is null", EsMeetingInviteRequest.class)
                    .setParameterList("ids", seriesIds)
                    .getResultList();
        }
    }
}
