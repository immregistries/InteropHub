package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;
import org.airahub.interophub.model.MeetingAction;
import org.airahub.interophub.model.MeetingActionType;
import org.airahub.interophub.model.UserAction;
import org.junit.jupiter.api.Test;

/** Pure-logic tests for the combined action queue: no database. */
class UserActionQueueServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 12, 0);

    @Test
    void meetingActionMapsToUserActionWithStableKeyAndSameBehavior() {
        MeetingAction meetingAction = new MeetingAction(42L, "IIS Sync", MeetingActionType.FINALIZE_AGENDA,
                "Finalize the agenda and send the final-agenda notice.", "/es/agenda?meetingId=42",
                NOW.minusDays(1), true);

        UserAction action = MeetingUserActionSource.toUserAction(meetingAction);

        assertEquals("MEETING", action.getSource());
        assertEquals("42:FINALIZE_AGENDA", action.getSourceKey());
        assertEquals("Finalize the agenda and send the final-agenda notice.", action.getTitle());
        assertEquals("IIS Sync", action.getContext());
        assertEquals("/es/agenda?meetingId=42", action.getHref());
        assertEquals("Open agenda", action.getLinkLabel());
        assertTrue(action.isOverdue());
        assertFalse(action.isActionableBeforeDue());
        assertTrue(action.isUnread());
    }

    @Test
    void meetingNoticeLinkKeepsScheduleNoticeLabel() {
        MeetingAction meetingAction = new MeetingAction(7L, "M", MeetingActionType.PUBLISH_NOTES, "x",
                MeetingActionQueueService.notesAvailableCommunicationHref(7L), NOW, false);
        assertEquals("Schedule notice", MeetingUserActionSource.linkLabel(meetingAction));
    }

    @Test
    void badgeCountsOverdueAndActionableButNotUpcomingOrSnoozed() {
        UserAction overdue = action("a", true, false);
        UserAction upcomingMeeting = action("b", false, false);
        UserAction openReview = action("c", false, true);
        UserAction snoozedOverdue = action("d", true, false).withPersonalState(null, NOW.plusDays(1));
        UserAction snoozeExpired = action("e", true, false).withPersonalState(NOW.minusDays(2), NOW.minusHours(1));

        int count = UserActionQueueService.countNeedsAttention(
                List.of(overdue, upcomingMeeting, openReview, snoozedOverdue, snoozeExpired), NOW);

        assertEquals(3, count);
        assertFalse(upcomingMeeting.needsAttention());
        assertTrue(openReview.needsAttention());
        assertFalse(snoozeExpired.isUnread());
    }

    private static UserAction action(String key, boolean overdue, boolean actionableBeforeDue) {
        return new UserAction("TEST", key, "Do " + key, "Context", "/x", "Open", NOW, overdue, actionableBeforeDue);
    }
}
