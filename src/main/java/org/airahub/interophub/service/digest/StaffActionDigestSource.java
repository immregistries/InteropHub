package org.airahub.interophub.service.digest;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.UserAction;
import org.airahub.interophub.service.HubLinkService;
import org.airahub.interophub.service.MeetingResponsibilityResolver;
import org.airahub.interophub.service.UserActionQueueService;
import org.airahub.interophub.service.UserActionSource;

/**
 * Digest source: every action-queue source's actions that need attention now
 * (docs/interophub-meeting-cadence-design.md's "daily staff reminder
 * digest", generalized in docs/topic-reference-review-rounds-design.md
 * Section 7), sent to the recipients each source names for each action.
 *
 * <p>For meeting actions those are the tiered set of people specifically
 * responsible for the meeting ({@link MeetingResponsibilityResolver}),
 * deliberately NOT the dashboard's eligibility rule (canControlMeeting, which
 * always includes every site admin unconditionally): a daily broadcast of the
 * entire org's backlog to every admin account reads as spam, not a targeted
 * reminder. Site admins only hear about a meeting here when nobody more
 * specific is already watching it. The in-app queue keeps using the broader
 * rule - an admin should still be able to open and act on anything from the
 * dashboard.
 *
 * <p>Also ignores the {@code since} delta window that other {@link DigestItemSource}
 * implementations rely on: an action's due-ness is a currently-true condition,
 * not a point-in-time event, so this always snapshots what needs attention
 * as of {@code until}. A recipient who has snoozed an action is not reminded
 * of it.
 */
public class StaffActionDigestSource implements DigestItemSource {

    public static final String SECTION_TITLE = "Action Needed";

    private final UserActionQueueService queueService;
    private final HubLinkService hubLinkService;

    public StaffActionDigestSource() {
        this.queueService = new UserActionQueueService();
        this.hubLinkService = new HubLinkService();
    }

    @Override
    public String key() {
        return "STAFF_ACTIONS";
    }

    @Override
    public boolean respectsCommunityUnsubscribe() {
        return false;
    }

    @Override
    public List<DigestNotice> collect(LocalDateTime since, LocalDateTime until) {
        Instant asOf = until.toInstant(ZoneOffset.UTC);

        Map<String, List<UserAction>> actionsByRecipientEmailNormalized = new LinkedHashMap<>();
        Map<String, String> recipientEmailByNormalized = new LinkedHashMap<>();
        Map<String, Long> recipientUserIdByNormalized = new LinkedHashMap<>();

        for (UserActionSource.DigestAssignment assignment : queueService.getDigestAssignments(asOf)) {
            UserAction action = assignment.action();
            for (UserActionSource.Recipient recipient : assignment.recipients()) {
                if (queueService.isSnoozed(recipient.userId(), action, until)) {
                    continue;
                }
                actionsByRecipientEmailNormalized
                        .computeIfAbsent(recipient.emailNormalized(), k -> new ArrayList<>())
                        .add(action);
                recipientEmailByNormalized.put(recipient.emailNormalized(), recipient.email());
                recipientUserIdByNormalized.put(recipient.emailNormalized(), recipient.userId());
            }
        }

        List<DigestNotice> notices = new ArrayList<>();
        for (Map.Entry<String, List<UserAction>> entry : actionsByRecipientEmailNormalized.entrySet()) {
            String emailNormalized = entry.getKey();
            notices.add(new DigestNotice(recipientEmailByNormalized.get(emailNormalized), emailNormalized,
                    recipientUserIdByNormalized.get(emailNormalized), SECTION_TITLE, buildBody(entry.getValue())));
        }
        return notices;
    }

    private String buildBody(List<UserAction> actions) {
        StringBuilder body = new StringBuilder();
        for (UserAction action : actions) {
            body.append("  - ").append(action.getTitle())
                    .append(" (").append(action.getContext()).append(")\n")
                    .append("    ").append(hubLinkService.buildLink(action.getHref())).append("\n");
        }
        return body.toString();
    }
}
