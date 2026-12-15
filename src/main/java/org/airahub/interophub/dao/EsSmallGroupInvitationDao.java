package org.airahub.interophub.dao;

import java.util.List;
import java.util.Optional;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsSmallGroupInvitation;

public class EsSmallGroupInvitationDao extends GenericDao<EsSmallGroupInvitation, Long> {

    public EsSmallGroupInvitationDao() {
        super(EsSmallGroupInvitation.class);
    }

    public Optional<EsSmallGroupInvitation> findByGroupAndEmail(Long smallGroupId, String emailNormalized) {
        if (smallGroupId == null || emailNormalized == null || emailNormalized.isBlank()) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupInvitation i where i.esSmallGroupId = :groupId"
                            + " and i.emailNormalized = :email",
                    EsSmallGroupInvitation.class)
                    .setParameter("groupId", smallGroupId)
                    .setParameter("email", emailNormalized)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    public Optional<EsSmallGroupInvitation> findByToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("from EsSmallGroupInvitation i where i.token = :token",
                    EsSmallGroupInvitation.class)
                    .setParameter("token", token)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    public List<EsSmallGroupInvitation> findBySmallGroupId(Long smallGroupId) {
        if (smallGroupId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupInvitation i where i.esSmallGroupId = :groupId"
                            + " order by i.esSmallGroupInvitationId",
                    EsSmallGroupInvitation.class)
                    .setParameter("groupId", smallGroupId)
                    .getResultList();
        }
    }
}
