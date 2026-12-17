package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.airahub.interophub.service.SmallGroupSetupRules.Facts;
import org.airahub.interophub.service.SmallGroupSetupRules.Key;
import org.airahub.interophub.service.SmallGroupSetupRules.State;
import org.airahub.interophub.service.SmallGroupSetupRules.Step;
import org.junit.jupiter.api.Test;

class SmallGroupSetupRulesTest {

    private static Step step(List<Step> steps, Key key) {
        for (Step step : steps) {
            if (step.key() == key) {
                return step;
            }
        }
        throw new AssertionError(key);
    }

    @Test
    void aNewGroupStartsWithItsDetailsAndWaitsOnTheRest() {
        List<Step> steps = SmallGroupSetupRules.steps(new Facts(false, false, false, false, 0, 0, 0, false, 0, 0, 0,
                null, 0));
        assertEquals(7, steps.size());
        assertEquals(State.TODO, step(steps, Key.DETAILS).state());
        assertEquals("Choose the meeting series.", step(steps, Key.DETAILS).status());
        assertEquals(State.WAITING, step(steps, Key.MEETINGS).state());
        assertEquals("Set the group details first.", step(steps, Key.MEETINGS).blockedBy());
        assertEquals(State.WAITING, step(steps, Key.INVITE).state());
        assertEquals("Open the participation page first.", step(steps, Key.INVITE).blockedBy());
        assertEquals(State.WAITING, step(steps, Key.KICKOFF).state());
        assertEquals(State.WAITING, step(steps, Key.ANSWERS).state());
        assertEquals(0, SmallGroupSetupRules.done(steps));
        for (int i = 0; i < steps.size(); i++) {
            assertEquals(i + 1, steps.get(i).number());
        }
    }

    @Test
    void meetingsNeedAZoomLinkAndInteropHubInvites() {
        List<Step> steps = SmallGroupSetupRules.steps(new Facts(true, true, true, true, 4, 4, 1, false, 0, 0, 0,
                null, 0));
        Step meetings = step(steps, Key.MEETINGS);
        assertEquals(State.TODO, meetings.state());
        assertEquals("4 meetings in the cycle: 4 without a Zoom link, 1 with invites sent from outside InteropHub.",
                meetings.status());
        steps = SmallGroupSetupRules.steps(new Facts(true, true, true, true, 4, 0, 0, false, 0, 0, 0, null, 0));
        assertEquals(State.DONE, step(steps, Key.MEETINGS).state());
        steps = SmallGroupSetupRules.steps(new Facts(true, true, true, true, 0, 0, 0, false, 0, 0, 0, null, 0));
        assertEquals("No meetings in the cycle yet.", step(steps, Key.MEETINGS).status());
    }

    @Test
    void aGuideCountsOnlyWhenItIsKeptToTheGroup() {
        Step guide = step(SmallGroupSetupRules.steps(new Facts(true, true, true, false, 0, 0, 0, false, 0, 0, 0,
                null, 0)), Key.GUIDE);
        assertEquals(State.TODO, guide.state());
        assertEquals("Linked, but anyone who can see the topic can read it.", guide.status());
        assertEquals(State.DONE, step(SmallGroupSetupRules.steps(new Facts(true, true, true, true, 0, 0, 0, false,
                0, 0, 0, null, 0)), Key.GUIDE).state());
    }

    @Test
    void afterInvitingTheAnswersAreFollowed() {
        List<Step> steps = SmallGroupSetupRules.steps(new Facts(true, true, true, true, 4, 0, 0, true, 1, 4, 3, 1,
                5));
        assertEquals(State.DONE, step(steps, Key.PARTICIPATION).state());
        assertEquals(State.DONE, step(steps, Key.INVITE).state());
        assertEquals("4 people invited.", step(steps, Key.INVITE).status());
        assertEquals("Round 1, 5 reviewers.", step(steps, Key.KICKOFF).status());
        assertEquals(State.TODO, step(steps, Key.ANSWERS).state());
        assertEquals("3 of 4 people answered.", step(steps, Key.ANSWERS).status());
        assertNull(step(steps, Key.ANSWERS).blockedBy());
        assertEquals(6, SmallGroupSetupRules.done(steps));
        assertTrue(step(steps, Key.MEETINGS).why().contains("Zoom link"));
    }
}
