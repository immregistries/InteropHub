package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.junit.jupiter.api.Test;

class SmallGroupCampaignRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 16, 10, 0);

    @Test
    void aBlankSendTimeMeansNowAndAPastOneIsRefused() {
        assertEquals(NOW, SmallGroupCampaignRules.sendTime(null, NOW));
        assertEquals(NOW, SmallGroupCampaignRules.sendTime(NOW.minusMinutes(3), NOW));
        assertEquals(NOW.plusDays(2), SmallGroupCampaignRules.sendTime(NOW.plusDays(2), NOW));
        assertThrows(IllegalArgumentException.class, () -> SmallGroupCampaignRules.sendTime(NOW.minusHours(1), NOW));
    }

    @Test
    void theReminderIsAtLeastADayAfterTheSend() {
        assertNull(SmallGroupCampaignRules.reminderTime(null, NOW));
        assertEquals(NOW.plusDays(3), SmallGroupCampaignRules.reminderTime(NOW.plusDays(3), NOW));
        assertThrows(IllegalArgumentException.class,
                () -> SmallGroupCampaignRules.reminderTime(NOW.plusHours(5), NOW));
    }

    @Test
    void aReminderGoesOnlyToPeopleEmailedMoreThanADayAgoWhoHaveNotAnswered() {
        EsSmallGroupInvitation invited = invitation(NOW.minusDays(3));
        assertTrue(SmallGroupCampaignRules.remindable(invited, NOW));

        assertFalse(SmallGroupCampaignRules.remindable(invitation(null), NOW), "never emailed");
        assertFalse(SmallGroupCampaignRules.remindable(invitation(NOW.minusHours(2)), NOW), "emailed today");

        EsSmallGroupInvitation answered = invitation(NOW.minusDays(3));
        answered.setAnswer(EsSmallGroupInvitation.Answer.FOLLOWING);
        assertFalse(SmallGroupCampaignRules.remindable(answered, NOW));

        EsSmallGroupInvitation bounced = invitation(NOW.minusDays(3));
        bounced.setBouncedAt(NOW.minusDays(3));
        assertFalse(SmallGroupCampaignRules.remindable(bounced, NOW));

        EsSmallGroupInvitation remindedToday = invitation(NOW.minusDays(3));
        remindedToday.setRemindedAt(NOW.minusHours(1));
        assertFalse(SmallGroupCampaignRules.remindable(remindedToday, NOW));

        EsSmallGroupInvitation remindedEarlier = invitation(NOW.minusDays(5));
        remindedEarlier.setRemindedAt(NOW.minusDays(2));
        assertTrue(SmallGroupCampaignRules.remindable(remindedEarlier, NOW), "further reminders by hand");
    }

    private static EsSmallGroupInvitation invitation(LocalDateTime invitedAt) {
        EsSmallGroupInvitation invitation = new EsSmallGroupInvitation();
        invitation.setInvitedAt(invitedAt);
        return invitation;
    }
}
