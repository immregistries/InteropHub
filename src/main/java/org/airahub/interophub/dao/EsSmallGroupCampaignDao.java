package org.airahub.interophub.dao;

import java.time.LocalDateTime;
import java.util.List;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.model.EsSmallGroupCampaign;

public class EsSmallGroupCampaignDao extends GenericDao<EsSmallGroupCampaign, Long> {

    public EsSmallGroupCampaignDao() {
        super(EsSmallGroupCampaign.class);
    }

    public List<EsSmallGroupCampaign> findBySmallGroupId(Long smallGroupId) {
        if (smallGroupId == null) {
            return List.of();
        }
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupCampaign c where c.esSmallGroupId = :groupId"
                            + " order by c.createdAt, c.esSmallGroupCampaignId",
                    EsSmallGroupCampaign.class)
                    .setParameter("groupId", smallGroupId)
                    .getResultList();
        }
    }

    /** Campaigns whose send time has come; their unsent invitations are due. */
    public List<EsSmallGroupCampaign> findDue(LocalDateTime now) {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupCampaign c where c.sendAt <= :now"
                            + " and exists (select 1 from EsSmallGroupInvitation i"
                            + " where i.esSmallGroupCampaignId = c.esSmallGroupCampaignId"
                            + " and i.invitedAt is null and i.answer is null and i.bouncedAt is null)"
                            + " order by c.sendAt, c.esSmallGroupCampaignId",
                    EsSmallGroupCampaign.class)
                    .setParameter("now", now)
                    .getResultList();
        }
    }

    /** Sent campaigns whose one planned reminder is due. */
    public List<EsSmallGroupCampaign> findReminderDue(LocalDateTime now) {
        try (org.hibernate.Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                    "from EsSmallGroupCampaign c where c.reminderAt <= :now and c.reminderSentAt is null"
                            + " and c.sentAt is not null order by c.reminderAt, c.esSmallGroupCampaignId",
                    EsSmallGroupCampaign.class)
                    .setParameter("now", now)
                    .getResultList();
        }
    }
}
