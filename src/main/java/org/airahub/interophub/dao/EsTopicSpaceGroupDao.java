package org.airahub.interophub.dao;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsTopicSpaceGroup;

public class EsTopicSpaceGroupDao extends GenericDao<EsTopicSpaceGroup, Long> {

    public EsTopicSpaceGroupDao() {
        super(EsTopicSpaceGroup.class);
    }

    public List<EsTopicSpaceGroup> findAllOrdered() {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsTopicSpaceGroup g"
                            + " order by g.displayOrder asc, lower(g.groupName) asc, g.esTopicSpaceGroupId asc",
                    EsTopicSpaceGroup.class)
                    .getResultList();
        }
    }

    public Optional<EsTopicSpaceGroup> findByName(String groupName) {
        if (groupName == null || groupName.isBlank()) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsTopicSpaceGroup g where lower(g.groupName) = :name", EsTopicSpaceGroup.class)
                    .setParameter("name", groupName.trim().toLowerCase())
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    /** How many Topic Spaces (active or not) are in each group, by group id. Groups with none are absent. */
    public Map<Long, Long> countSpacesByGroup() {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<Object[]> rows = session.createQuery(
                    "select s.esTopicSpaceGroupId, count(s) from EsTopicSpace s"
                            + " where s.esTopicSpaceGroupId is not null group by s.esTopicSpaceGroupId",
                    Object[].class)
                    .getResultList();
            Map<Long, Long> counts = new HashMap<>();
            for (Object[] row : rows) {
                counts.put((Long) row[0], (Long) row[1]);
            }
            return counts;
        }
    }

    public EsTopicSpaceGroup saveOrUpdate(EsTopicSpaceGroup group) {
        org.hibernate.Transaction tx = null;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            tx = session.beginTransaction();
            EsTopicSpaceGroup merged = session.merge(group);
            tx.commit();
            return merged;
        } catch (Exception ex) {
            if (tx != null) {
                tx.rollback();
            }
            throw ex;
        }
    }

    /**
     * Removes a group. Its spaces move to "No group" first, in the same transaction (the foreign key also
     * says ON DELETE SET NULL). Returns how many spaces were moved.
     */
    public int removeGroup(Long groupId) {
        org.hibernate.Transaction tx = null;
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            tx = session.beginTransaction();
            int moved = session.createMutationQuery(
                    "update EsTopicSpace s set s.esTopicSpaceGroupId = null where s.esTopicSpaceGroupId = :groupId")
                    .setParameter("groupId", groupId)
                    .executeUpdate();
            EsTopicSpaceGroup group = session.get(EsTopicSpaceGroup.class, groupId);
            if (group != null) {
                session.remove(group);
            }
            tx.commit();
            return moved;
        } catch (Exception ex) {
            if (tx != null) {
                tx.rollback();
            }
            throw ex;
        }
    }
}
