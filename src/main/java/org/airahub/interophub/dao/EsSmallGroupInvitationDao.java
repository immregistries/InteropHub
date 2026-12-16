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

    /** The invitation tied to this account for the Small Group, if any. */
    public Optional<EsSmallGroupInvitation> findByGroupAndUser(Long smallGroupId, Long userId) {
        if (smallGroupId == null || userId == null) {
            return Optional.empty();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupInvitation i where i.esSmallGroupId = :groupId and i.userId = :userId"
                            + " order by i.esSmallGroupInvitationId",
                    EsSmallGroupInvitation.class)
                    .setParameter("groupId", smallGroupId)
                    .setParameter("userId", userId)
                    .setMaxResults(1)
                    .uniqueResultOptional();
        }
    }

    /** A campaign's invitations still waiting for their email: not sent, not answered, not bounced. */
    public List<EsSmallGroupInvitation> findUnsentByCampaignId(Long campaignId) {
        if (campaignId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupInvitation i where i.esSmallGroupCampaignId = :campaignId"
                            + " and i.invitedAt is null and i.answer is null and i.bouncedAt is null"
                            + " order by i.esSmallGroupInvitationId",
                    EsSmallGroupInvitation.class)
                    .setParameter("campaignId", campaignId)
                    .getResultList();
        }
    }

    public List<EsSmallGroupInvitation> findByCampaignId(Long campaignId) {
        if (campaignId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupInvitation i where i.esSmallGroupCampaignId = :campaignId"
                            + " order by i.esSmallGroupInvitationId",
                    EsSmallGroupInvitation.class)
                    .setParameter("campaignId", campaignId)
                    .getResultList();
        }
    }
}
