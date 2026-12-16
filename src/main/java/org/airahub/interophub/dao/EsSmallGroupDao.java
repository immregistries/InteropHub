package org.airahub.interophub.dao;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsSmallGroup;

public class EsSmallGroupDao extends GenericDao<EsSmallGroup, Long> {

    public EsSmallGroupDao() {
        super(EsSmallGroup.class);
    }

    public List<EsSmallGroup> findByInitiativeId(Long initiativeId) {
        if (initiativeId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroup g where g.esInitiativeId = :id"
                            + " order by g.cycleStartDate, g.esSmallGroupId",
                    EsSmallGroup.class)
                    .setParameter("id", initiativeId)
                    .getResultList();
        }
    }

    public Optional<EsSmallGroup> findInInitiative(Long initiativeId, Long smallGroupId) {
        if (initiativeId == null || smallGroupId == null) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroup g where g.esInitiativeId = :initiativeId and g.esSmallGroupId = :id",
                    EsSmallGroup.class)
                    .setParameter("initiativeId", initiativeId)
                    .setParameter("id", smallGroupId)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    public List<EsSmallGroup> findByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroup g where g.esSmallGroupId in :ids",
                    EsSmallGroup.class)
                    .setParameterList("ids", ids)
                    .getResultList();
        }
    }

    /** Small Groups on a topic whose participation page is open. */
    public List<EsSmallGroup> findOpenByTopicId(Long topicId) {
        if (topicId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroup g where g.esTopicId = :topicId and g.participationOpen = true"
                            + " and g.status not in (:closed, :cancelled) order by g.esSmallGroupId",
                    EsSmallGroup.class)
                    .setParameter("topicId", topicId)
                    .setParameter("closed", EsSmallGroup.Status.CLOSED)
                    .setParameter("cancelled", EsSmallGroup.Status.CANCELLED)
                    .getResultList();
        }
    }

    /** Small Groups whose participation page is open and that aren't finished. */
    public List<EsSmallGroup> findAccepting() {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroup g where g.participationOpen = true"
                            + " and g.status not in (:closed, :cancelled) order by g.esSmallGroupId",
                    EsSmallGroup.class)
                    .setParameter("closed", EsSmallGroup.Status.CLOSED)
                    .setParameter("cancelled", EsSmallGroup.Status.CANCELLED)
                    .getResultList();
        }
    }

    /** Small Groups that keep the given guide document as theirs. */
    public List<EsSmallGroup> findByGuideDocumentId(Long guideDocumentId) {
        if (guideDocumentId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroup g where g.guideDocumentId = :doc order by g.esSmallGroupId",
                    EsSmallGroup.class)
                    .setParameter("doc", guideDocumentId)
                    .getResultList();
        }
    }

    /** Small Groups on these meeting series that aren't closed or cancelled. */
    public List<EsSmallGroup> findLiveBySeriesIds(Collection<Long> seriesIds) {
        if (seriesIds == null || seriesIds.isEmpty()) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsSmallGroup g where g.esTopicMeetingId in (:ids)"
                    + " and g.status not in (:closed, :cancelled)", EsSmallGroup.class)
                    .setParameterList("ids", seriesIds)
                    .setParameter("closed", EsSmallGroup.Status.CLOSED)
                    .setParameter("cancelled", EsSmallGroup.Status.CANCELLED)
                    .getResultList();
        }
    }
}
