package org.airahub.interophub.service;

import java.time.Instant;
import java.util.List;
import org.airahub.interophub.model.UserAction;

/**
 * One producer of {@link UserAction}s for the combined action queue
 * ({@link UserActionQueueService}). Sources derive actions from their own
 * authoritative state; the queue service adds personal read/snooze state.
 */
public interface UserActionSource {

    /** Stable name stored in {@code es_user_action_state.source}; at most 32 characters. */
    String source();

    /** The user's current actions from this source, without personal state. */
    List<UserAction> visibleActions(Long userId, Instant now);

    /**
     * Every action from this source that needs attention now, with the people
     * the daily staff digest should remind about it. Recipients may differ
     * from who sees the action in the queue (see StaffActionDigestSource).
     */
    List<DigestAssignment> actionsForDigest(Instant now);

    /**
     * True when the user may hold read/snooze state on the action with this
     * key, i.e. it is (or could be) in their queue. Unknown or malformed keys
     * return false.
     */
    boolean canHoldState(Long userId, String sourceKey);

    record Recipient(Long userId, String email, String emailNormalized) {
    }

    record DigestAssignment(UserAction action, List<Recipient> recipients) {
    }
}
