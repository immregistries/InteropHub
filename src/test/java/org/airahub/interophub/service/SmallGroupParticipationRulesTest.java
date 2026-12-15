package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;
import org.airahub.interophub.model.EsInitiativeMember.MemberStatus;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupInvitation.Answer;
import org.airahub.interophub.model.EsSmallGroupParticipant.Level;
import org.airahub.interophub.service.SmallGroupParticipationRules.ParticipantChange;
import org.airahub.interophub.service.SmallGroupParticipationRules.Plan;
import org.junit.jupiter.api.Test;

class SmallGroupParticipationRulesTest {

    private static final LocalDateTime CLOSE = LocalDateTime.of(2027, 1, 15, 17, 0);

    @Test
    void thePageTakesAnswersOnceOpenedUntilTheGroupIsFinished() {
        assertFalse(SmallGroupParticipationRules.accepting(false, EsSmallGroup.Status.RECRUITING));
        assertTrue(SmallGroupParticipationRules.accepting(true, EsSmallGroup.Status.PLANNING));
        assertTrue(SmallGroupParticipationRules.accepting(true, EsSmallGroup.Status.HANDOFF));
        assertFalse(SmallGroupParticipationRules.accepting(true, EsSmallGroup.Status.CLOSED));
        assertFalse(SmallGroupParticipationRules.accepting(true, EsSmallGroup.Status.CANCELLED));
    }

    @Test
    void groupRegistrationClosesAtItsTimeAndNeverWithoutOne() {
        assertFalse(SmallGroupParticipationRules.groupClosed(null, CLOSE.plusYears(1)));
        assertFalse(SmallGroupParticipationRules.groupClosed(CLOSE, CLOSE.minusMinutes(1)));
        assertTrue(SmallGroupParticipationRules.groupClosed(CLOSE, CLOSE));
        assertTrue(SmallGroupParticipationRules.groupClosed(CLOSE, CLOSE.plusDays(1)));
    }

    @Test
    void onlyTheFourStep1ChoicesAreAccepted() {
        assertEquals(Answer.REVIEWER, SmallGroupParticipationRules.parseChoice(" reviewer "));
        assertNull(SmallGroupParticipationRules.parseChoice("OPTED_OUT"));
        assertNull(SmallGroupParticipationRules.parseChoice(""));
        assertThrows(IllegalArgumentException.class,
                () -> SmallGroupParticipationRules.plan(null, null, null, false));
    }

    @Test
    void afterTheCloseTheGroupChoiceGoesAwayExceptForGroupMembers() {
        assertEquals(SmallGroupParticipationRules.CHOICES, SmallGroupParticipationRules.offered(false, null));
        assertEquals(List.of(Answer.REVIEWER, Answer.FOLLOWING, Answer.DECLINED),
                SmallGroupParticipationRules.offered(true, Level.REVIEWER));
        assertEquals(SmallGroupParticipationRules.CHOICES, SmallGroupParticipationRules.offered(true, Level.GROUP));
    }

    @Test
    void choosingGroupAddsAJoinedParticipant() {
        Plan plan = SmallGroupParticipationRules.plan(Answer.GROUP, null, null, false);
        assertEquals(ParticipantChange.ADD, plan.participant());
        assertEquals(Level.GROUP, plan.level());
        assertEquals(MemberStatus.JOINED, plan.memberStatus());
        assertTrue(plan.onRoster());
        assertFalse(plan.refused());

        Plan joined = SmallGroupParticipationRules.plan(Answer.REVIEWER, null, MemberStatus.JOINED, false);
        assertEquals(ParticipantChange.ADD, joined.participant());
        assertEquals(Level.REVIEWER, joined.level());
        assertNull(joined.memberStatus());
    }

    @Test
    void switchingBetweenGroupAndReviewerChangesTheLevel() {
        Plan down = SmallGroupParticipationRules.plan(Answer.REVIEWER, Level.GROUP, MemberStatus.JOINED, true);
        assertEquals(ParticipantChange.CHANGE_LEVEL, down.participant());
        assertEquals(Level.REVIEWER, down.level());

        Plan up = SmallGroupParticipationRules.plan(Answer.GROUP, Level.REVIEWER, MemberStatus.JOINED, false);
        assertEquals(ParticipantChange.CHANGE_LEVEL, up.participant());
        assertEquals(Level.GROUP, up.level());

        Plan same = SmallGroupParticipationRules.plan(Answer.GROUP, Level.GROUP, MemberStatus.JOINED, true);
        assertEquals(ParticipantChange.NONE, same.participant());
        assertFalse(same.refused());
    }

    @Test
    void movingIntoTheGroupAfterTheCloseIsRefused() {
        assertTrue(SmallGroupParticipationRules.plan(Answer.GROUP, null, null, true).refused());
        assertTrue(SmallGroupParticipationRules.plan(Answer.GROUP, Level.REVIEWER, MemberStatus.JOINED, true)
                .refused());
        assertFalse(SmallGroupParticipationRules.plan(Answer.REVIEWER, null, null, true).refused());
    }

    @Test
    void followingRemovesAParticipantButLeavesTheRosterStatus() {
        Plan plan = SmallGroupParticipationRules.plan(Answer.FOLLOWING, Level.GROUP, MemberStatus.JOINED, false);
        assertEquals(ParticipantChange.REMOVE, plan.participant());
        assertNull(plan.memberStatus());
        assertTrue(plan.followTopic());
        assertFalse(plan.onRoster());

        assertEquals(ParticipantChange.NONE,
                SmallGroupParticipationRules.plan(Answer.FOLLOWING, null, null, false).participant());
    }

    @Test
    void decliningIsAnActiveNoForProspectsAndInviteesOnly() {
        assertEquals(MemberStatus.DECLINED,
                SmallGroupParticipationRules.plan(Answer.DECLINED, null, MemberStatus.PROSPECT, false).memberStatus());
        assertEquals(MemberStatus.DECLINED,
                SmallGroupParticipationRules.plan(Answer.DECLINED, null, MemberStatus.INVITED, false).memberStatus());
        Plan joined = SmallGroupParticipationRules.plan(Answer.DECLINED, Level.REVIEWER, MemberStatus.JOINED, false);
        assertNull(joined.memberStatus());
        assertEquals(ParticipantChange.REMOVE, joined.participant());
        assertNull(SmallGroupParticipationRules.plan(Answer.DECLINED, null, null, false).memberStatus());
    }

    @Test
    void theCurrentAnswerFollowsTheParticipantRow() {
        assertEquals(Answer.GROUP, SmallGroupParticipationRules.current(null, Level.GROUP));
        assertEquals(Answer.REVIEWER, SmallGroupParticipationRules.current(Answer.GROUP, Level.REVIEWER));
        assertNull(SmallGroupParticipationRules.current(Answer.REVIEWER, null));
        assertEquals(Answer.FOLLOWING, SmallGroupParticipationRules.current(Answer.FOLLOWING, null));
    }

    @Test
    void theTimelineSaysWhatWasAnswered() {
        assertEquals("Ana answered Reviewer on the participation page.",
                SmallGroupParticipationRules.timelineText("Ana", null, Answer.REVIEWER));
        assertEquals("Ana changed their answer from Group to Following on the participation page.",
                SmallGroupParticipationRules.timelineText("Ana", Answer.GROUP, Answer.FOLLOWING));
    }

    @Test
    void invitationTokensAreLongRandomAndUrlSafe() {
        String one = SmallGroupParticipationService.newToken();
        String two = SmallGroupParticipationService.newToken();
        assertEquals(43, one.length());
        assertTrue(one.matches("[A-Za-z0-9_-]+"));
        assertFalse(one.equals(two));
    }

    @Test
    void stoppingFollowingOrOptingOutEndsParticipationButKeepsTheRosterStatus() {
        assertEquals(Answer.OPTED_OUT, SmallGroupParticipationRules.parseAnswer("opted_out"));
        assertNull(SmallGroupParticipationRules.parseChoice("OPTED_OUT"));
        for (Answer exit : SmallGroupParticipationRules.EXITS) {
            Plan plan = SmallGroupParticipationRules.plan(exit, Level.GROUP, MemberStatus.JOINED, false);
            assertEquals(ParticipantChange.REMOVE, plan.participant());
            assertNull(plan.memberStatus());
            assertFalse(plan.followTopic());
            assertEquals(ParticipantChange.NONE,
                    SmallGroupParticipationRules.plan(exit, null, MemberStatus.PROSPECT, false).participant());
            assertNull(SmallGroupParticipationRules.plan(exit, null, MemberStatus.PROSPECT, false).memberStatus());
        }
    }
}
