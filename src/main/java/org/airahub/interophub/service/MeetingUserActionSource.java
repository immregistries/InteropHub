package org.airahub.interophub.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.MeetingAction;
import org.airahub.interophub.model.MeetingActionType;
import org.airahub.interophub.model.UserAction;

/**
 * Meeting-cadence actions ({@link MeetingActionQueueService}) as a
 * {@link UserActionSource}. Source key: {@code <meetingId>:<actionType>}.
 * Meeting actions need attention only once due ({@code actionableBeforeDue}
 * is false), so the queue and badge behave as they did before the queue was
 * generalized.
 */
public class MeetingUserActionSource implements UserActionSource {

    public static final String SOURCE = "MEETING";

    private final MeetingActionQueueService meetingActionQueueService;
    private final MeetingResponsibilityResolver responsibilityResolver;
    private final MeetingAuthorizationService authorizationService;
    private final EsMeetingDao meetingDao;

    public MeetingUserActionSource() {
        this.meetingActionQueueService = new MeetingActionQueueService();
        this.responsibilityResolver = new MeetingResponsibilityResolver();
        this.authorizationService = new MeetingAuthorizationService();
        this.meetingDao = new EsMeetingDao();
    }

    @Override
    public String source() {
        return SOURCE;
    }

    @Override
    public List<UserAction> visibleActions(Long userId, Instant now) {
        List<UserAction> actions = new ArrayList<>();
        for (MeetingAction action : meetingActionQueueService.getVisibleMeetingActions(userId, now)) {
            actions.add(toUserAction(action));
        }
        return actions;
    }

    @Override
    public List<DigestAssignment> actionsForDigest(Instant now) {
        List<DigestAssignment> assignments = new ArrayList<>();
        for (MeetingActionQueueService.MeetingWithAction pair : meetingActionQueueService.getAllDueOrOverdueActions(now)) {
            List<Recipient> recipients = new ArrayList<>();
            for (MeetingResponsibilityResolver.Responsible responsible : resolveResponsible(pair.meeting(), pair.action())) {
                recipients.add(new Recipient(responsible.userId(), responsible.email(), responsible.emailNormalized()));
            }
            assignments.add(new DigestAssignment(toUserAction(pair.action()), recipients));
        }
        return assignments;
    }

    @Override
    public boolean canHoldState(Long userId, String sourceKey) {
        if (userId == null || sourceKey == null) {
            return false;
        }
        int colon = sourceKey.indexOf(':');
        if (colon <= 0) {
            return false;
        }
        Long meetingId;
        try {
            meetingId = Long.parseLong(sourceKey.substring(0, colon));
            MeetingActionType.valueOf(sourceKey.substring(colon + 1));
        } catch (IllegalArgumentException ex) {
            return false;
        }
        EsMeeting meeting = meetingDao.findById(meetingId).orElse(null);
        return meeting != null && authorizationService.canControlMeeting(userId, meeting);
    }

    public static String sourceKey(Long meetingId, MeetingActionType type) {
        return meetingId + ":" + type.name();
    }

    static UserAction toUserAction(MeetingAction action) {
        return new UserAction(SOURCE, sourceKey(action.getEsMeetingId(), action.getActionType()),
                action.getInstruction(), action.getMeetingName(), action.getHref(), linkLabel(action),
                action.getDueAt(), action.isOverdue(), false);
    }

    static String linkLabel(MeetingAction action) {
        if (action.getHref() != null && action.getHref().startsWith("/es/meeting-communication")) {
            return "Schedule notice";
        }
        return switch (action.getActionType()) {
            case PUBLISH_PROPOSED_AGENDA, FINALIZE_AGENDA -> "Open agenda";
            case CLOSE_MEETING, PUBLISH_NOTES -> "Open meeting workspace";
        };
    }

    private List<MeetingResponsibilityResolver.Responsible> resolveResponsible(EsMeeting meeting, MeetingAction action) {
        if (action.getActionType() == MeetingActionType.PUBLISH_NOTES) {
            return responsibilityResolver.resolveForNotesPublishing(meeting);
        }
        if (action.getActionType() == MeetingActionType.PUBLISH_PROPOSED_AGENDA
                || action.getActionType() == MeetingActionType.FINALIZE_AGENDA) {
            return responsibilityResolver.resolveForAgendaOwnership(meeting);
        }
        return responsibilityResolver.resolveForMeeting(meeting);
    }
}
