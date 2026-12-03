package org.airahub.interophub.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.User;
import org.airahub.interophub.model.UserAction;
import org.airahub.interophub.service.ReviewRows.RoundRow;

/**
 * Review rounds in the action queue and the "Action needed" badge (rounds design
 * Section 7). Two kinds of action, both counting from the moment the round opens
 * ({@code actionableBeforeDue}):
 *
 * <ul>
 * <li>Reviewer: "Review <i>Topic</i> (Round 2, v0.3.0)" while the round is Open or
 * Past due and the reviewer is Invited, Not started, or Started. Key
 * {@code <roundId>:<userId>}.</li>
 * <li>Round author: "Respond to 5 overall reviews for <i>Topic</i> Round 2" once the
 * round is Past due and overall reviews are still open. Key {@code <roundId>:AUTHOR}.</li>
 * </ul>
 *
 * Both disappear when the round is superseded or cancelled, because only active
 * rounds produce actions.
 */
public class ReviewUserActionSource implements UserActionSource {

    public static final String SOURCE = "REVIEW";
    static final String AUTHOR = "AUTHOR";

    private final GuideReviewService reviews;
    private final UserDao userDao;

    public ReviewUserActionSource() {
        this(new GuideReviewService(), new UserDao());
    }

    ReviewUserActionSource(GuideReviewService reviews, UserDao userDao) {
        this.reviews = reviews;
        this.userDao = userDao;
    }

    @Override
    public String source() {
        return SOURCE;
    }

    @Override
    public List<UserAction> visibleActions(Long userId, Instant now) {
        if (userId == null) {
            return List.of();
        }
        List<UserAction> actions = new ArrayList<>();
        for (GuideReviewService.QueueItem item : reviews.queueFor(userId)) {
            actions.add(toAction(item, now));
        }
        return actions;
    }

    @Override
    public List<DigestAssignment> actionsForDigest(Instant now) {
        List<DigestAssignment> assignments = new ArrayList<>();
        for (GuideReviewService.QueueItem item : reviews.queueForAll()) {
            User user = userDao == null ? null : userDao.findById(item.userId()).orElse(null);
            if (user == null || user.getStatus() == User.UserStatus.DELETED) {
                continue;
            }
            assignments.add(new DigestAssignment(toAction(item, now),
                    List.of(new Recipient(user.getUserId(), user.getEmail(), user.getEmailNormalized()))));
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
        long roundId;
        try {
            roundId = Long.parseLong(sourceKey.substring(0, colon));
        } catch (NumberFormatException ex) {
            return false;
        }
        String who = sourceKey.substring(colon + 1);
        if (AUTHOR.equals(who)) {
            return reviews.involved(roundId, userId, true);
        }
        return who.equals(Long.toString(userId)) && reviews.involved(roundId, userId, false);
    }

    static String sourceKey(long roundId, long userId, boolean author) {
        return roundId + ":" + (author ? AUTHOR : Long.toString(userId));
    }

    static UserAction toAction(GuideReviewService.QueueItem item, Instant now) {
        RoundRow round = item.round();
        String topic = item.topic().name;
        String title;
        String href;
        String linkLabel;
        if (item.author()) {
            title = "Respond to " + item.openSummaries() + " overall review" + (item.openSummaries() == 1 ? "" : "s")
                    + " for " + topic + " Round " + round.number;
            href = "/es/topic-guide-comments/" + item.topic().id + "?document="
                    + URLEncoder.encode(item.document().documentKey, StandardCharsets.UTF_8);
            linkLabel = "Open comments";
        } else {
            title = "Review " + topic + " (Round " + round.number + ", " + round.label + ")";
            href = "/guide/open?doc=" + URLEncoder.encode(item.document().documentKey, StandardCharsets.UTF_8)
                    + "&label=" + URLEncoder.encode(round.label, StandardCharsets.UTF_8) + "&lens=review";
            linkLabel = "Open the guide";
        }
        String context = item.document().title + " Topic Reference, review round " + round.number;
        LocalDateTime dueUtc = toUtc(round.closesAt);
        boolean overdue = dueUtc != null && !LocalDateTime.ofInstant(now, ZoneOffset.UTC).isBefore(dueUtc);
        return new UserAction(SOURCE, sourceKey(round.id, item.userId(), item.author()), title, context, href, linkLabel,
                dueUtc, overdue, true);
    }

    /** Guide rows hold server-local times; the queue shows UTC like meeting actions. */
    private static LocalDateTime toUtc(LocalDateTime serverTime) {
        if (serverTime == null) {
            return null;
        }
        return LocalDateTime.ofInstant(serverTime.atZone(ZoneId.systemDefault()).toInstant(), ZoneOffset.UTC);
    }
}
