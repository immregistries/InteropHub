package org.airahub.interophub.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.airahub.interophub.dao.UserActionStateDao;
import org.airahub.interophub.model.UserAction;
import org.airahub.interophub.model.UserActionState;

/**
 * The combined action queue: every {@link UserActionSource}'s actions for a
 * user, with personal read/snooze state attached. Read by the header "Action
 * needed" badge, the welcome page queue, the read/snooze servlet and the
 * daily staff digest, so they all agree. See
 * docs/topic-reference-review-rounds-design.md, Section 7.
 *
 * <p>To add a source, implement {@link UserActionSource} and add it to
 * {@link #defaultSources()}.
 */
public class UserActionQueueService {

    private final List<UserActionSource> sources;
    private final UserActionStateDao stateDao;
    private final Clock clock;

    public UserActionQueueService() {
        this(defaultSources(), new UserActionStateDao(), Clock.systemUTC());
    }

    UserActionQueueService(List<UserActionSource> sources, UserActionStateDao stateDao, Clock clock) {
        this.sources = List.copyOf(sources);
        this.stateDao = stateDao;
        this.clock = clock;
    }

    static List<UserActionSource> defaultSources() {
        return List.of(new MeetingUserActionSource(), new ReviewUserActionSource(),
                new SmallGroupInvitationActionSource(), new SmallGroupMeetingsActionSource());
    }

    /** The user's actions from every source, each with the user's read/snooze state. */
    public List<UserAction> getVisibleActions(Long userId) {
        if (userId == null) {
            return List.of();
        }
        Instant now = clock.instant();
        List<UserAction> all = new ArrayList<>();
        for (UserActionSource source : sources) {
            all.addAll(attachPersonalState(userId, source.source(), source.visibleActions(userId, now)));
        }
        return all;
    }

    /** Unsnoozed actions that need attention now: the number on the header badge. */
    public int countNeedsAttention(Long userId) {
        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        return countNeedsAttention(getVisibleActions(userId), nowUtc);
    }

    static int countNeedsAttention(List<UserAction> actions, LocalDateTime nowUtc) {
        int count = 0;
        for (UserAction action : actions) {
            if (action.needsAttention() && !action.isSnoozed(nowUtc)) {
                count++;
            }
        }
        return count;
    }

    /** Every source's digest assignments as of {@code now}, before any per-recipient snooze filtering. */
    public List<UserActionSource.DigestAssignment> getDigestAssignments(Instant now) {
        List<UserActionSource.DigestAssignment> all = new ArrayList<>();
        for (UserActionSource source : sources) {
            all.addAll(source.actionsForDigest(now));
        }
        return all;
    }

    /** True when the user has snoozed this action past {@code nowUtc}. */
    public boolean isSnoozed(Long userId, UserAction action, LocalDateTime nowUtc) {
        return stateDao.findOne(userId, action.getSource(), action.getSourceKey())
                .map(UserActionState::getSnoozedUntil)
                .map(until -> until.isAfter(nowUtc))
                .orElse(false);
    }

    /** The source with this name, or null. */
    public UserActionSource findSource(String source) {
        for (UserActionSource candidate : sources) {
            if (candidate.source().equals(source)) {
                return candidate;
            }
        }
        return null;
    }

    private List<UserAction> attachPersonalState(Long userId, String source, List<UserAction> actions) {
        if (actions.isEmpty()) {
            return actions;
        }
        List<String> keys = actions.stream().map(UserAction::getSourceKey).distinct().collect(Collectors.toList());
        Map<String, UserActionState> stateByKey = stateDao.findByUserAndKeys(userId, source, keys).stream()
                .collect(Collectors.toMap(UserActionState::getSourceKey, s -> s, (first, second) -> first));
        List<UserAction> merged = new ArrayList<>(actions.size());
        for (UserAction action : actions) {
            UserActionState state = stateByKey.get(action.getSourceKey());
            merged.add(state == null ? action : action.withPersonalState(state.getReadAt(), state.getSnoozedUntil()));
        }
        return merged;
    }
}
