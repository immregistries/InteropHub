package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.UserAction;
import org.junit.jupiter.api.Test;

class SmallGroupInvitationActionSourceTest {

    private static SmallGroupInvitationActionSource.Pending pending() {
        EsSmallGroup group = new EsSmallGroup();
        group.setEsSmallGroupId(7L);
        group.setSmallGroupName("Cycle 1");
        group.setEsTopicId(77L);
        EsInitiative initiative = new EsInitiative();
        initiative.setInitiativeName("Indiana School Roster");
        initiative.setPrimaryEsTopicId(70L);
        return new SmallGroupInvitationActionSource.Pending(group, initiative);
    }

    @Test
    void theActionInvitesToTheGroupAndLinksToItsParticipationPage() {
        UserAction action = SmallGroupInvitationActionSource.toAction(pending());
        assertEquals(SmallGroupInvitationActionSource.SOURCE, action.getSource());
        assertEquals("7", action.getSourceKey());
        assertEquals("You're invited to the Cycle 1 work group", action.getTitle());
        assertEquals("/es/work-group/7?via=banner", action.getHref());
        assertTrue(action.needsAttention());
    }

    @Test
    void theBannerShowsOnTheGroupTopicAndThePrimaryTopicOnly() {
        assertTrue(pending().onTopic(77L));
        assertTrue(pending().onTopic(70L));
        assertFalse(pending().onTopic(5L));
        assertFalse(pending().onTopic(null));
    }

    @Test
    void onlyInvitationsACampaignSentAndNoOneAnsweredAreWaiting() {
        org.airahub.interophub.model.EsSmallGroupInvitation invitation =
                new org.airahub.interophub.model.EsSmallGroupInvitation();
        assertFalse(SmallGroupInvitationActionSource.waiting(invitation));
        invitation.setInvitedAt(java.time.LocalDateTime.now());
        assertTrue(SmallGroupInvitationActionSource.waiting(invitation));
        invitation.setAnswer(org.airahub.interophub.model.EsSmallGroupInvitation.Answer.FOLLOWING);
        assertFalse(SmallGroupInvitationActionSource.waiting(invitation));
    }

    @Test
    void keysAreSmallGroupIds() {
        assertEquals(7L, SmallGroupInvitationActionSource.parse(" 7 "));
        assertNull(SmallGroupInvitationActionSource.parse("7:3"));
        assertNull(SmallGroupInvitationActionSource.parse(""));
    }
}
