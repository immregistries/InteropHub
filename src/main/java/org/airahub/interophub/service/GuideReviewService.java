package org.airahub.interophub.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideRows.AuditRow;
import org.airahub.interophub.service.GuideRows.CommentRow;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.GuideRows.Person;
import org.airahub.interophub.service.GuideRows.TopicRow;
import org.airahub.interophub.service.GuideRows.UrlBinding;
import org.airahub.interophub.service.ReviewRows.AnswerRow;
import org.airahub.interophub.service.ReviewRows.MemberRow;
import org.airahub.interophub.service.ReviewRows.Option;
import org.airahub.interophub.service.ReviewRows.QuestionRow;
import org.airahub.interophub.service.ReviewRows.RoundData;
import org.airahub.interophub.service.ReviewRows.RoundRow;
import org.airahub.interophub.service.ReviewRows.SmallGroupRow;
import org.airahub.interophub.service.ReviewRows.SourceRow;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Review rounds and review questions: contract Sections 11 and 12
 * (docs/tasks/topic-reference-comments-api-contract.md), rounds design Sections 3 to
 * 5 and 10. Rounds are coordination only: nothing here allows or blocks a comment.
 *
 * <p>Reviewer status is computed ({@link ReviewStatus}); this service stores only the
 * reviewer's own decisions and keeps {@code completed_at} in step through
 * {@link #syncCompletion}, which also fires the "review complete" notice.
 */
public class GuideReviewService implements GuideCommentService.ReviewHook {
    private static final Logger LOGGER = Logger.getLogger(GuideReviewService.class.getName());

    static final int MAX_QUESTIONS = 20;
    static final Duration CONFIRM_EVERYONE_AFTER = Duration.ofDays(90);
    private static final int MAX_FOCUS = 1000;
    private static final int MAX_QUESTION_TEXT = 300;
    private static final int MAX_OPTION = 200;
    private static final int MAX_SHORT = 200;
    private static final int MAX_LONG = 4000;
    private static final int MAX_NOTE = 500;
    private static final List<String> OPTION_KEYS = List.of("a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l");
    private static final String OTHER = "other";
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final Set<String> SUMMARY_FIELDS = Set.of("text", "pageUrl", "expectedUpdatedAt");
    private static final Set<String> CREATE_FIELDS = Set.of("label", "startsAt", "remindAt", "closesAt", "focus",
            "roundAuthorUserId", "confirmMode", "reviewers", "smallGroups", "grantSpaceAccess", "copyQuestionIds");
    private static final Set<String> PATCH_FIELDS = Set.of("label", "startsAt", "remindAt", "closesAt", "focus",
            "roundAuthorUserId", "addReviewers", "addSmallGroups", "removeReviewers", "grantSpaceAccess", "state",
            "expectedUpdatedAt");
    private static final Set<String> ANSWER_FIELDS = Set.of("choices", "otherText", "text", "note");
    private static final Set<String> QUESTION_FIELDS = Set.of("anchor", "blockIndex", "snippet", "text", "type",
            "options", "allowOther", "required");
    private static final Set<String> QUESTION_PATCH_FIELDS = Set.of("anchor", "blockIndex", "snippet", "text", "type",
            "options", "allowOther", "required", "state", "resolutionNote", "expectedUpdatedAt");

    private final Store store;
    private final ReviewNotifier notifier;
    private final Clock clock;
    private final ThreadRenderer threads;

    public GuideReviewService() {
        this(new HibernateGuideReviewStore(), Clock.systemDefaultZone());
    }

    private GuideReviewService(Store store, Clock clock) {
        this(store, new EmailReviewNotifier(store, clock), clock, null);
    }

    GuideReviewService(Store store, ReviewNotifier notifier, Clock clock, ThreadRenderer threads) {
        this.store = store;
        this.notifier = notifier;
        this.clock = clock;
        this.threads = threads == null ? new LazyThreads() : threads;
    }

    // ------------------------------------------------------------------
    // 11.2 to 11.4: the reviewer's side
    // ------------------------------------------------------------------

    /** Contract 11.2: the caller's place in the guide's active round, or {@code review: null}. */
    public JSONObject review(User user, String documentKey, String pageUrl, String label) {
        Loaded loaded = requireView(user, documentKey);
        String pageLabel = pageLabel(loaded, label, pageUrl);
        JSONObject json = new JSONObject();
        json.put("serverTime", ApiTime.format(now()));
        json.put("review", reviewJson(loaded, user, pageLabel));
        return json;
    }

    /** Contract 11.3: create or replace the caller's overall comment for the round. */
    public SummaryResult summary(User user, Long tokenId, String documentKey, long roundId, JSONObject body) {
        refuseUnknown(body, SUMMARY_FIELDS);
        Loaded loaded = requireComment(user, documentKey);
        RoundRow round = roundOf(loaded, roundId);
        MemberRow member = memberOf(round, user);
        if (member == null) {
            throw GuideApiException.forbidden("You are not a reviewer in this review round.");
        }
        if (!round.active()) {
            throw GuideApiException.invalidState("This review round is not open.");
        }
        String text = GuideCommentService.requiredText(body);
        String madeOnLabel = writeLabel(loaded, body);
        LocalDateTime now = now();
        CommentRow existing = liveSummary(loaded.document.id, round.id, user.getUserId());
        long commentId;
        boolean created;
        if (existing != null) {
            if ("CLOSED".equals(existing.state)) {
                throw GuideApiException.invalidState("This overall review is closed.");
            }
            checkExpected(body, existing.updatedAt, () -> threads.thread(user, existing.id).toString());
            if (!text.equals(existing.text)) {
                AuditRow audit = audit(existing.id, user, tokenId, now, "text", existing.text, text);
                existing.text = text;
                existing.editedAt = now;
                existing.updatedAt = now;
                store.updateComment(existing, List.of(audit));
            }
            commentId = existing.id;
            created = false;
        } else {
            CommentRow row = new CommentRow();
            row.documentId = loaded.document.id;
            row.anchor = ReviewRows.DOCUMENT_ANCHOR;
            row.text = text;
            row.state = "OPEN";
            row.userId = user.getUserId();
            row.createdAt = now;
            row.updatedAt = now;
            row.madeOnLabel = madeOnLabel;
            row.reviewRoundId = round.id;
            store.insertComment(row, List.of(
                    audit(null, user, tokenId, now, "anchor", null, ReviewRows.DOCUMENT_ANCHOR),
                    audit(null, user, tokenId, now, "reviewRoundId", null, Long.toString(round.id)),
                    audit(null, user, tokenId, now, "text", null, text)));
            commentId = row.id;
            created = true;
            if (member.declinedRoundAt != null || (member.needsConfirmation && member.confirmedAt == null)) {
                accept(member, loaded.topic, user, now, false);
            }
        }
        syncCompletion(round);
        return new SummaryResult(commentId, created, threads.thread(user, commentId));
    }

    /** Contract 11.4: {@code accept}, {@code not_this_round}, or {@code opt_out_future}. */
    public JSONObject respond(User user, String documentKey, long roundId, JSONObject body) {
        refuseUnknown(body, Set.of("response"));
        Loaded loaded = requireView(user, documentKey);
        RoundRow round = roundOf(loaded, roundId);
        MemberRow member = memberOf(round, user);
        if (member == null) {
            throw GuideApiException.forbidden("You are not a reviewer in this review round.");
        }
        if (!round.active()) {
            throw GuideApiException.invalidState("This review round is not open.");
        }
        Object raw = body.opt("response");
        String response = raw instanceof String text ? text.trim().toLowerCase(Locale.ROOT) : "";
        LocalDateTime now = now();
        boolean optedOut = store.optOuts(loaded.topic.id).containsKey(user.getUserId());
        switch (response) {
            case "accept" -> {
                if (member.declinedRoundAt != null || optedOut
                        || (member.needsConfirmation && member.confirmedAt == null)) {
                    accept(member, loaded.topic, user, now, true);
                } else {
                    follow(loaded.topic, user);
                }
            }
            case "not_this_round", "opt_out_future" -> {
                boolean changed = false;
                if (member.declinedRoundAt == null) {
                    member.declinedRoundAt = now;
                    changed = true;
                }
                if ("opt_out_future".equals(response) && !optedOut) {
                    store.setOptOut(user.getUserId(), loaded.topic.id, now);
                    changed = true;
                }
                if (changed) {
                    member.respondedAt = now;
                    member.updatedAt = now;
                    store.saveMembers(List.of(member));
                }
            }
            default -> throw GuideApiException.invalidField("response",
                    "Response must be accept, not_this_round, or opt_out_future.");
        }
        syncCompletion(round);
        JSONObject json = new JSONObject();
        json.put("serverTime", ApiTime.format(now()));
        json.put("review", reviewJson(loaded, user, null));
        return json;
    }

    // ------------------------------------------------------------------
    // 11.5 to 11.7: the topic team's side
    // ------------------------------------------------------------------

    /** Contract 11.5: every round of the guide, newest first, with rosters. */
    public JSONObject rounds(User user, String documentKey) {
        Loaded loaded = requireAuthor(user, documentKey);
        List<RoundRow> rounds = new ArrayList<>(store.rounds(loaded.document.id));
        rounds.sort(Comparator.comparingInt((RoundRow r) -> r.number).reversed());
        List<CommentRow> comments = store.comments(loaded.document.id);
        Map<Long, LocalDateTime> optOuts = store.optOuts(loaded.topic.id);
        JSONArray array = new JSONArray();
        for (RoundRow round : rounds) {
            array.put(roundJson(loaded, data(round, rounds), comments, optOuts, Map.of()));
        }
        JSONObject json = new JSONObject();
        json.put("serverTime", ApiTime.format(now()));
        json.put("rounds", array);
        return json;
    }

    /** Contract 11.6. */
    public RoundResult createRound(User user, Long tokenId, String documentKey, JSONObject body, boolean dryRun) {
        refuseUnknown(body, CREATE_FIELDS);
        Loaded loaded = requireAuthor(user, documentKey);
        if (!loaded.document.active) {
            throw GuideApiException.documentInactive();
        }
        LocalDateTime now = now();
        List<RoundRow> rounds = new ArrayList<>(store.rounds(loaded.document.id));
        String label = roundLabel(loaded, body);
        LocalDateTime closesAt = requiredTime(body, "closesAt");
        if (!closesAt.isAfter(now)) {
            throw GuideApiException.invalidField("closesAt", "closesAt must be in the future.");
        }
        LocalDateTime startsAt = body.has("startsAt") && !body.isNull("startsAt") ? requiredTime(body, "startsAt") : now;
        LocalDateTime remindAt;
        if (body.has("remindAt") && !body.isNull("remindAt")) {
            remindAt = requiredTime(body, "remindAt");
        } else {
            remindAt = closesAt.minusDays(2);
            if (remindAt.isBefore(startsAt)) {
                remindAt = startsAt;
            }
        }
        checkOrder(startsAt, remindAt, closesAt);
        long authorId = roundAuthor(loaded, body, user.getUserId());
        String focus = focus(body);
        for (RoundRow other : rounds) {
            if (ReviewRows.PLANNED.equals(other.state)) {
                throw GuideApiException.invalidState("This guide already has a planned review round. Edit it instead.");
            }
        }
        RoundRow previous = previousRound(rounds, null);
        String confirmMode = confirmMode(body, previous, now);
        boolean grant = optionalBoolean(body, "grantSpaceAccess");
        List<QuestionRow> copies = copyQuestions(body, previous, user, now);

        RoundRow round = new RoundRow();
        round.documentId = loaded.document.id;
        round.number = rounds.stream().mapToInt(r -> r.number).max().orElse(0) + 1;
        round.label = label;
        round.state = ReviewRows.PLANNED;
        round.authorUserId = authorId;
        round.focus = focus;
        round.startsAt = startsAt;
        round.remindAt = remindAt;
        round.closesAt = closesAt;
        round.confirmMode = confirmMode;
        round.createdByUserId = user.getUserId();
        round.createdAt = now;
        round.updatedByUserId = user.getUserId();
        round.updatedAt = now;

        Roster roster = new Roster();
        List<MemberRow> previousMembers = previous == null ? List.of() : store.members(previous.id);
        if (body.has("reviewers") && !body.isNull("reviewers")) {
            for (Candidate candidate : candidates(body, "reviewers", dryRun)) {
                admit(loaded, user, roster, candidate, grant, dryRun);
            }
        } else {
            Map<Long, LocalDateTime> optOuts = store.optOuts(loaded.topic.id);
            for (MemberRow carried : previousMembers) {
                if (carried.declinedRoundAt != null || optOuts.containsKey(carried.userId)) {
                    continue;
                }
                User person = store.user(carried.userId);
                if (person != null) {
                    admit(loaded, user, roster, new Candidate(person, null, carried.userId), grant, dryRun);
                }
            }
        }
        List<SourceRow> sources = fromSmallGroups(loaded, user, body, "smallGroups", List.of(), roster, grant,
                dryRun, now);
        List<MemberRow> members = newMembers(round, roster, previousMembers, loaded.topic, user, now);
        JSONArray signals = signals(loaded, rounds, previous, members);

        List<RoundRow> others = new ArrayList<>();
        boolean opening = !startsAt.isAfter(now);
        if (opening) {
            others.addAll(open(round, rounds, members, now));
        }
        JSONObject change = new JSONObject();
        change.put("documentKey", loaded.document.documentKey);
        change.put("action", "create");
        change.put("roundNumber", round.number);
        change.put("label", label);
        change.put("state", api(round.state));
        change.put("startsAt", ApiTime.format(startsAt));
        change.put("remindAt", ApiTime.format(remindAt));
        change.put("closesAt", ApiTime.format(closesAt));
        change.put("roundAuthorUserId", authorId);
        change.put("confirmMode", api(confirmMode));
        change.put("reviewers", members.size());
        if (!sources.isEmpty()) {
            change.put("smallGroups", sourcesChange(sources));
        }
        change.put("copiedQuestions", copies.size());
        if (!dryRun) {
            store.saveRound(round, others, members, List.of(), copies,
                    change(loaded, "reviewRound", change, round, user, tokenId));
            for (SourceRow source : sources) {
                source.roundId = round.id;
            }
            store.saveSources(sources);
            change.put("roundId", round.id);
            if (opening) {
                safely(() -> notifier.roundOpened(round, members));
            }
        }
        JSONObject json = roundJson(loaded, new RoundData(round, null, members, copies, List.of()),
                store.comments(loaded.document.id), store.optOuts(loaded.topic.id), roster.pending, sources);
        json.put("skipped", roster.skipped);
        json.put("signals", signals);
        json.put("dryRun", dryRun);
        return new RoundResult(dryRun ? 200 : 201, json);
    }

    /** Contract 11.7. */
    public JSONObject patchRound(User user, Long tokenId, String documentKey, long roundId, JSONObject body,
            boolean dryRun) {
        refuseUnknown(body, PATCH_FIELDS);
        Loaded loaded = requireAuthor(user, documentKey);
        RoundRow stored = roundOf(loaded, roundId);
        if (stored.finished()) {
            throw GuideApiException.invalidState("A superseded or cancelled review round cannot be changed.");
        }
        List<RoundRow> rounds = new ArrayList<>(store.rounds(loaded.document.id));
        List<CommentRow> comments = store.comments(loaded.document.id);
        if (body.has("expectedUpdatedAt") && !body.isNull("expectedUpdatedAt")) {
            checkExpected(body, stored.updatedAt, () -> roundJson(loaded, data(stored, rounds), comments,
                    store.optOuts(loaded.topic.id), Map.of()).toString());
        }
        LocalDateTime now = now();
        RoundRow round = stored.copy();
        JSONObject change = new JSONObject();
        if (body.has("label")) {
            requirePlanned(round, "label");
            String label = roundLabel(loaded, body);
            recordChange(change, "label", round.label, label);
            round.label = label;
        }
        if (body.has("startsAt")) {
            requirePlanned(round, "startsAt");
            LocalDateTime startsAt = requiredTime(body, "startsAt");
            recordChange(change, "startsAt", ApiTime.format(round.startsAt), ApiTime.format(startsAt));
            round.startsAt = startsAt;
        }
        if (body.has("remindAt")) {
            LocalDateTime remindAt = requiredTime(body, "remindAt");
            recordChange(change, "remindAt", ApiTime.format(round.remindAt), ApiTime.format(remindAt));
            if (!remindAt.equals(round.remindAt) && remindAt.isAfter(now)) {
                round.reminderSentAt = null;
            }
            round.remindAt = remindAt;
        }
        if (body.has("closesAt")) {
            LocalDateTime closesAt = requiredTime(body, "closesAt");
            recordChange(change, "closesAt", ApiTime.format(round.closesAt), ApiTime.format(closesAt));
            round.closesAt = closesAt;
        }
        checkOrder(round.startsAt, round.remindAt, round.closesAt);
        if (body.has("focus")) {
            String focus = focus(body);
            recordChange(change, "focus", round.focus, focus);
            round.focus = focus;
        }
        if (body.has("roundAuthorUserId")) {
            long authorId = roundAuthor(loaded, body, round.authorUserId);
            recordChange(change, "roundAuthorUserId", round.authorUserId, authorId);
            round.authorUserId = authorId;
        }
        boolean cancelling = false;
        if (body.has("state")) {
            Object raw = body.get("state");
            if (!(raw instanceof String text) || !"CANCELLED".equalsIgnoreCase(text.trim())) {
                throw GuideApiException.invalidField("state", "A review round's state can only be set to CANCELLED.");
            }
            cancelling = true;
            recordChange(change, "state", api(round.state), "cancelled");
            round.state = ReviewRows.CANCELLED;
            round.cancelledAt = now;
            round.cancelledByUserId = user.getUserId();
        }

        List<MemberRow> current = store.members(round.id);
        Roster roster = new Roster();
        List<MemberRow> added = new ArrayList<>();
        List<Long> removedIds = new ArrayList<>();
        List<SourceRow> existingSources = round.id == null ? List.of() : store.sources(round.id);
        List<SourceRow> newSources = new ArrayList<>();
        boolean adding = body.has("addReviewers") && !body.isNull("addReviewers");
        boolean addingGroups = body.has("addSmallGroups") && !body.isNull("addSmallGroups");
        if (!cancelling && (adding || addingGroups)) {
            boolean grant = optionalBoolean(body, "grantSpaceAccess");
            for (MemberRow member : current) {
                roster.users.add(member.userId);
            }
            if (adding) {
                Set<Long> inAudience = audienceUserIds(existingSources, store.optOuts(loaded.topic.id));
                for (Candidate candidate : candidates(body, "addReviewers", dryRun)) {
                    Long id = candidate.user() == null ? null : candidate.user().getUserId();
                    boolean member = id != null && inAudience.contains(id);
                    admit(loaded, user, roster, member
                            ? new Candidate(candidate.user(), candidate.email(), id, true) : candidate, grant, dryRun);
                }
            }
            newSources.addAll(fromSmallGroups(loaded, user, body, "addSmallGroups", existingSources, roster, grant,
                    dryRun, now));
            if (!newSources.isEmpty()) {
                change.put("addSmallGroups", sourcesChange(newSources));
            }
            RoundRow previous = previousRound(rounds, round);
            List<MemberRow> previousMembers = previous == null ? List.of() : store.members(previous.id);
            added.addAll(newMembers(round, roster, previousMembers, loaded.topic, user, now));
            if (round.active()) {
                for (MemberRow member : added) {
                    if (member.needsConfirmation) {
                        member.invitedAt = now;
                    }
                }
            }
            if (!added.isEmpty()) {
                change.put("addReviewers", new JSONArray(added.stream().map(m -> m.userId).toList()));
            }
        }
        if (!cancelling && body.has("removeReviewers") && !body.isNull("removeReviewers")) {
            Object raw = body.get("removeReviewers");
            if (!(raw instanceof JSONArray array)) {
                throw GuideApiException.invalidField("removeReviewers", "removeReviewers must be a list of user ids.");
            }
            List<Long> removedUsers = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                long userId = positiveLong(array.get(i), "removeReviewers");
                for (MemberRow member : current) {
                    if (member.userId == userId && member.id != null && !removedIds.contains(member.id)) {
                        removedIds.add(member.id);
                        removedUsers.add(userId);
                    }
                }
            }
            if (!removedUsers.isEmpty()) {
                change.put("removeReviewers", new JSONArray(removedUsers));
            }
        }

        List<MemberRow> kept = new ArrayList<>();
        for (MemberRow member : current) {
            if (!removedIds.contains(member.id)) {
                kept.add(member);
            }
        }
        kept.addAll(added);
        List<RoundRow> others = new ArrayList<>();
        boolean opening = false;
        if (!cancelling && ReviewRows.PLANNED.equals(round.state) && !round.startsAt.isAfter(now)) {
            others.addAll(open(round, rounds, kept, now));
            opening = true;
            recordChange(change, "state", "planned", "open");
        } else if (!cancelling && ReviewRows.PAST_DUE.equals(round.state) && round.closesAt.isAfter(now)) {
            round.state = ReviewRows.OPEN;
            round.summarySentAt = null;
            recordChange(change, "state", "past_due", "open");
        } else if (!cancelling && ReviewRows.OPEN.equals(round.state) && !round.closesAt.isAfter(now)) {
            round.state = ReviewRows.PAST_DUE;
            round.summarySentAt = now;
            recordChange(change, "state", "open", "past_due");
        }
        if (change.isEmpty()) {
            JSONObject json = roundJson(loaded, data(stored, rounds), comments, store.optOuts(loaded.topic.id), Map.of());
            json.put("skipped", roster.skipped);
            json.put("addedCount", 0);
            json.put("signals", new JSONArray());
            json.put("dryRun", dryRun);
            return json;
        }
        round.updatedByUserId = user.getUserId();
        round.updatedAt = now;
        change.put("documentKey", loaded.document.documentKey);
        change.put("roundId", round.id);
        change.put("action", "update");
        List<MemberRow> toSave = new ArrayList<>(opening ? kept : added);
        if (!dryRun) {
            store.saveRound(round, others, toSave, removedIds, List.of(),
                    change(loaded, "reviewRound", change, round, user, tokenId));
            for (SourceRow source : newSources) {
                source.roundId = round.id;
            }
            store.saveSources(newSources);
            if (opening) {
                safely(() -> notifier.roundOpened(round, kept));
            } else if (round.active() && !added.isEmpty()) {
                safely(() -> notifier.reviewersAdded(round, added));
            }
            if (round.active()) {
                syncCompletion(round);
            }
        }
        List<RoundRow> all = new ArrayList<>();
        for (RoundRow other : rounds) {
            all.add(other.id != null && other.id.equals(round.id) ? round : other);
        }
        RoundData data = new RoundData(round, ReviewStatus.nextOpenedAt(round, all), kept,
                store.questions(round.id), store.answers(round.id));
        List<SourceRow> allSources = new ArrayList<>(existingSources);
        allSources.addAll(newSources);
        JSONObject json = roundJson(loaded, data, comments, store.optOuts(loaded.topic.id), roster.pending, allSources);
        json.put("skipped", roster.skipped);
        json.put("addedCount", added.size());
        json.put("signals", signals(loaded, rounds, previousRound(rounds, round), added));
        json.put("dryRun", dryRun);
        return json;
    }

    // ------------------------------------------------------------------
    // For InteropHub pages: the champion view (rounds design 9) and the
    // reviewer picker (4.0, 4.0.1)
    // ------------------------------------------------------------------

    /** True when the user may run review rounds on the guide: a champion, Support, or space admin. */
    public boolean canManage(User user, long documentId) {
        if (user == null) {
            return false;
        }
        DocumentRow document = store.documentById(documentId);
        TopicRow topic = document == null ? null : store.topic(document.topicId);
        return topic != null && store.canEdit(user, topic);
    }

    /** The topic a guide belongs to, or null. */
    public Long topicIdOf(long documentId) {
        DocumentRow document = store.documentById(documentId);
        return document == null ? null : document.topicId;
    }

    /**
     * The people already on the guide's planned round, or else its active round:
     * "already on this round" in the reviewer picker.
     */
    public List<Long> currentRoster(long documentId) {
        RoundRow planned = null;
        RoundRow active = null;
        for (RoundRow round : store.rounds(documentId)) {
            if (ReviewRows.PLANNED.equals(round.state)) {
                planned = round;
            } else if (round.active()) {
                active = round;
            }
        }
        RoundRow chosen = planned != null ? planned : active;
        if (chosen == null) {
            return List.of();
        }
        return store.members(chosen.id).stream().map(m -> m.userId).toList();
    }

    /**
     * The negative signals of rounds design 4.0 as short notes, by user id, for the
     * reviewer picker and the start form: asked not to be included (with the date),
     * stepped out of earlier rounds, did not start the last round. Only the topic
     * team sees these; callers check {@link #canManage}.
     */
    public Map<Long, List<String>> signalNotes(long documentId) {
        Map<Long, List<String>> notes = new LinkedHashMap<>();
        DocumentRow document = store.documentById(documentId);
        if (document == null) {
            return notes;
        }
        List<RoundRow> rounds = new ArrayList<>(store.rounds(documentId));
        rounds.sort(Comparator.comparingInt((RoundRow r) -> r.number));
        for (Map.Entry<Long, LocalDateTime> optOut : store.optOuts(document.topicId).entrySet()) {
            notes.computeIfAbsent(optOut.getKey(), key -> new ArrayList<>())
                    .add("Asked not to be included in future review rounds for this topic ("
                            + ReviewTimes.date(optOut.getValue()) + ")");
        }
        Map<Long, List<Integer>> declined = new LinkedHashMap<>();
        for (RoundRow round : rounds) {
            if (ReviewRows.CANCELLED.equals(round.state) || ReviewRows.PLANNED.equals(round.state)) {
                continue;
            }
            for (MemberRow member : store.members(round.id)) {
                if (member.declinedRoundAt != null) {
                    declined.computeIfAbsent(member.userId, key -> new ArrayList<>()).add(round.number);
                }
            }
        }
        for (Map.Entry<Long, List<Integer>> entry : declined.entrySet()) {
            notes.computeIfAbsent(entry.getKey(), key -> new ArrayList<>())
                    .add("Stepped out of " + ReviewTimes.roundList(entry.getValue()));
        }
        RoundRow last = previousRound(rounds, null);
        if (last != null && last.openedAt != null) {
            for (ReviewStatus.Reviewer reviewer : ReviewStatus.compute(data(last, rounds),
                    store.comments(documentId)).values()) {
                if (ReviewStatus.NOT_STARTED.equals(reviewer.status) || ReviewStatus.INVITED.equals(reviewer.status)) {
                    notes.computeIfAbsent(reviewer.member.userId, key -> new ArrayList<>())
                            .add("Did not start Round " + last.number);
                }
            }
        }
        return notes;
    }

    /** A person who may be the round author (rounds design 4, step 3). */
    public record AuthorChoice(long userId, String displayName) {
    }

    /**
     * The topic's champions, plus the caller and the given current author, for the
     * round author choice. The service still checks the one chosen.
     */
    public List<AuthorChoice> authorChoices(User user, String documentKey, Long currentAuthorId) {
        Loaded loaded = requireAuthor(user, documentKey);
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(user.getUserId());
        if (currentAuthorId != null) {
            ids.add(currentAuthorId);
        }
        ids.addAll(store.championIds(loaded.topic.id));
        Map<Long, Person> people = store.people(ids);
        List<AuthorChoice> choices = new ArrayList<>();
        for (Long id : ids) {
            Person person = people.get(id);
            if (person != null) {
                choices.add(new AuthorChoice(id, person.displayName == null ? "" : person.displayName));
            }
        }
        return choices;
    }

    /** One round on a reviewer's "My reviews" list (rounds design 6.2). */
    public record MyReview(RoundRow round, DocumentRow document, TopicRow topic, String status,
            boolean completedAfterClose, int commentCount, Long summaryCommentId, String summaryText,
            String summaryUpdatedAt, boolean summaryClosed, int questions, int requiredQuestions, int answered,
            int requiredAnswered, String labelUrl, String authorName) {
    }

    /**
     * The user's review rounds: active rounds first, then the most recent finished
     * ones (at most {@code limit} in all). Planned rounds are not shown to reviewers.
     */
    public List<MyReview> myReviews(User user, int limit) {
        List<RoundRow> rounds = new ArrayList<>();
        for (Long roundId : store.roundIdsForMember(user.getUserId())) {
            RoundRow round = store.round(roundId);
            if (round != null && round.openedAt != null && !ReviewRows.CANCELLED.equals(round.state)) {
                rounds.add(round);
            }
        }
        rounds.sort(Comparator.comparing((RoundRow r) -> !r.active())
                .thenComparing(r -> r.openedAt, Comparator.reverseOrder()));
        List<MyReview> reviews = new ArrayList<>();
        for (RoundRow round : rounds) {
            if (reviews.size() >= limit) {
                break;
            }
            DocumentRow document = store.documentById(round.documentId);
            TopicRow topic = document == null ? null : store.topic(document.topicId);
            if (document == null || topic == null || !canRead(user, topic, document)) {
                continue;
            }
            RoundData data = data(round, store.rounds(round.documentId));
            ReviewStatus.Reviewer me = ReviewStatus.compute(data, store.comments(round.documentId))
                    .get(user.getUserId());
            if (me == null) {
                continue;
            }
            ReviewStatus.QuestionCounts counts = ReviewStatus.questionCounts(data.questions());
            CommentRow summary = me.summary;
            reviews.add(new MyReview(round, document, topic, me.status, me.completedAfterClose(round),
                    me.commentCount, summary == null ? null : summary.id, summary == null ? null : summary.text,
                    summary == null ? null : ApiTime.format(summary.updatedAt),
                    summary != null && "CLOSED".equals(summary.state), counts.total(), counts.required(),
                    me.answered, me.requiredAnswered, labelUrl(document, round.label), authorName(round)));
        }
        return reviews;
    }

    private String authorName(RoundRow round) {
        Person person = store.people(List.of(round.authorUserId)).get(round.authorUserId);
        return person == null || person.displayName == null || person.displayName.isBlank()
                ? "the round author" : person.displayName;
    }

    /**
     * Comments, replies, and answers on the round in the last day ("New comments
     * since yesterday", rounds design 9, and the daily digest of Section 8).
     */
    /** One new comment or reply: where it is (anchor, or null for a reply), who wrote it, and its text. */
    public record CommentLine(long commentId, String anchor, boolean reply, String author, String text,
            LocalDateTime at) {
    }

    /** One new or changed answer. */
    public record AnswerLine(long questionId, String questionText, String author, String answer, String note,
            LocalDateTime at) {
    }

    public record Activity(List<CommentLine> comments, List<AnswerLine> answers) {

        public boolean isEmpty() {
            return comments.isEmpty() && answers.isEmpty();
        }
    }

    public Activity activitySince(RoundRow round, LocalDateTime since) {
        List<CommentRow> rows = new ArrayList<>();
        Map<Long, CommentRow> byId = new HashMap<>();
        for (CommentRow row : store.comments(round.documentId)) {
            byId.put(row.id, row);
            if (!row.deleted() && !row.withdrawn() && row.createdAt != null && !row.createdAt.isBefore(since)) {
                rows.add(row);
            }
        }
        List<QuestionRow> questions = store.questions(round.id);
        Map<Long, QuestionRow> questionById = new HashMap<>();
        for (QuestionRow question : questions) {
            questionById.put(question.id, question);
        }
        List<AnswerRow> answers = new ArrayList<>();
        for (AnswerRow answer : store.answers(round.id)) {
            QuestionRow question = questionById.get(answer.questionId);
            if (question != null && !ReviewRows.Q_WITHDRAWN.equals(question.state) && answer.updatedAt != null
                    && !answer.updatedAt.isBefore(since)) {
                answers.add(answer);
            }
        }
        Set<Long> ids = new LinkedHashSet<>();
        rows.forEach(c -> ids.add(c.userId));
        answers.forEach(a -> ids.add(a.userId));
        Map<Long, Person> people = store.people(ids);
        List<CommentLine> comments = new ArrayList<>();
        for (CommentRow row : rows) {
            CommentRow top = row;
            while (top.parentId != null && byId.containsKey(top.parentId)) {
                top = byId.get(top.parentId);
            }
            comments.add(new CommentLine(row.id, top.anchor, row.parentId != null, name(people, row.userId), row.text,
                    row.createdAt));
        }
        comments.sort(Comparator.comparing((CommentLine c) -> c.anchor() == null ? "" : c.anchor())
                .thenComparing(CommentLine::at));
        List<AnswerLine> answerLines = new ArrayList<>();
        answers.sort(Comparator.comparing((AnswerRow a) -> questionById.get(a.questionId).createdAt)
                .thenComparing(a -> a.updatedAt));
        for (AnswerRow answer : answers) {
            QuestionRow question = questionById.get(answer.questionId);
            answerLines.add(new AnswerLine(question.id, question.text, name(people, answer.userId),
                    answerSummary(question, answer), answer.note, answer.updatedAt));
        }
        return new Activity(comments, answerLines);
    }

    private static String name(Map<Long, Person> people, long userId) {
        Person person = people.get(userId);
        return person == null || person.displayName == null ? "" : person.displayName;
    }

    /** An answer in words: "Yes", "Option A; Other: both", or the text. */
    static String answerSummary(QuestionRow question, AnswerRow answer) {
        if (answer.text != null) {
            return answer.text;
        }
        Map<String, String> names = new HashMap<>();
        for (Option option : displayOptions(question)) {
            names.put(option.key(), option.text());
        }
        List<String> parts = new ArrayList<>();
        for (String key : answer.choices) {
            if (OTHER.equals(key)) {
                parts.add("Other: " + (answer.otherText == null ? "" : answer.otherText));
            } else {
                parts.add(names.getOrDefault(key, key));
            }
        }
        return parts.isEmpty() ? "(no options chosen)" : String.join("; ", parts);
    }

    /** The round, for pages that have its id from a form. Topic team only. */
    public RoundRow roundFor(User user, String documentKey, long roundId) {
        Loaded loaded = requireAuthor(user, documentKey);
        return roundOf(loaded, roundId);
    }

    // ------------------------------------------------------------------
    // Section 12: review questions
    // ------------------------------------------------------------------

    /** Contract 12.3. */
    public JSONObject questions(User user, String documentKey, long roundId) {
        Loaded loaded = requireView(user, documentKey);
        RoundRow round = roundOf(loaded, roundId);
        boolean author = loaded.canEdit;
        MemberRow member = memberOf(round, user);
        if (!author && (member == null || ReviewRows.PLANNED.equals(round.state))) {
            throw GuideApiException.forbidden("Only the round's reviewers and the topic team can see its questions.");
        }
        RoundData data = data(round, store.rounds(loaded.document.id));
        Map<Long, ReviewStatus.Reviewer> statuses = ReviewStatus.compute(data, store.comments(loaded.document.id));
        Map<Long, Person> people = store.people(peopleIds(data));
        List<QuestionRow> questions = new ArrayList<>(data.questions());
        questions.sort(QUESTION_ORDER);
        JSONArray array = new JSONArray();
        for (QuestionRow question : questions) {
            if (!author && ReviewRows.Q_WITHDRAWN.equals(question.state)) {
                continue;
            }
            array.put(questionJson(question, round, data, statuses, user.getUserId(), author, people));
        }
        JSONObject json = new JSONObject();
        json.put("serverTime", ApiTime.format(now()));
        json.put("roundId", round.id);
        json.put("roundNumber", round.number);
        json.put("roundState", round.state);
        json.put("questions", array);
        return json;
    }

    /** Contract 12.4, {@code POST}: create or replace the caller's answer. */
    public JSONObject answer(User user, String documentKey, long roundId, long questionId, JSONObject body) {
        refuseUnknown(body, ANSWER_FIELDS);
        AnswerTarget target = answerTarget(user, documentKey, roundId, questionId);
        QuestionRow question = target.question;
        LocalDateTime now = now();
        AnswerRow parsed = parseAnswer(question, body);
        AnswerRow existing = null;
        for (AnswerRow answer : store.answers(target.round.id)) {
            if (answer.questionId == question.id && answer.userId == user.getUserId()) {
                existing = answer;
            }
        }
        AnswerRow row = existing == null ? new AnswerRow() : existing;
        boolean changed = existing == null || !row.choices.equals(parsed.choices)
                || !Objects.equals(row.otherText, parsed.otherText) || !Objects.equals(row.text, parsed.text)
                || !Objects.equals(row.note, parsed.note);
        if (changed) {
            row.questionId = question.id;
            row.userId = user.getUserId();
            row.choices = parsed.choices;
            row.otherText = parsed.otherText;
            row.text = parsed.text;
            row.note = parsed.note;
            if (row.createdAt == null) {
                row.createdAt = now;
            }
            row.updatedAt = now;
            if (question.lockedAt == null) {
                question.lockedAt = now;
            }
            question.updatedAt = now;
            store.saveAnswer(row, question);
        }
        if (target.member.declinedRoundAt != null
                || (target.member.needsConfirmation && target.member.confirmedAt == null)) {
            accept(target.member, target.loaded.topic, user, now, false);
        }
        syncCompletion(target.round);
        return questionFor(target.loaded, target.round, question.id, user);
    }

    /** Contract 12.4, {@code DELETE}: clear the caller's answer. */
    public void clearAnswer(User user, String documentKey, long roundId, long questionId) {
        AnswerTarget target = answerTarget(user, documentKey, roundId, questionId);
        for (AnswerRow answer : store.answers(target.round.id)) {
            if (answer.questionId == questionId && answer.userId == user.getUserId()) {
                target.question.updatedAt = now();
                store.deleteAnswer(answer, target.question);
                syncCompletion(target.round);
                return;
            }
        }
    }

    /** Contract 12.5. */
    public RoundResult createQuestion(User user, Long tokenId, String documentKey, long roundId, JSONObject body,
            boolean dryRun) {
        refuseUnknown(body, QUESTION_FIELDS);
        Loaded loaded = requireAuthor(user, documentKey);
        if (!loaded.document.active) {
            throw GuideApiException.documentInactive();
        }
        RoundRow round = roundOf(loaded, roundId);
        if (round.finished()) {
            throw GuideApiException.invalidState("Questions can only be added to a planned, open, or past-due round.");
        }
        List<RoundRow> rounds = store.rounds(loaded.document.id);
        RoundData before = data(round, rounds);
        long live = before.questions().stream().filter(q -> !ReviewRows.Q_WITHDRAWN.equals(q.state)).count();
        if (live >= MAX_QUESTIONS) {
            throw GuideApiException.invalidState("A review round can have at most 20 questions.");
        }
        LocalDateTime now = now();
        QuestionRow question = new QuestionRow();
        question.roundId = round.id;
        placeQuestion(question, body, true);
        if (!body.has("text")) {
            throw GuideApiException.invalidField("text", "Question text must be 1 to 300 characters on one line.");
        }
        question.text = questionText(body);
        question.type = questionType(body);
        question.options = options(body, question.type);
        question.allowOther = allowOther(body, question.type);
        question.required = requiredFlag(body);
        question.state = ReviewRows.Q_OPEN;
        question.createdByUserId = user.getUserId();
        question.createdAt = now;
        question.updatedByUserId = user.getUserId();
        question.updatedAt = now;

        List<QuestionRow> after = new ArrayList<>(before.questions());
        after.add(question);
        List<MemberRow> reopened = reopened(loaded, before, after);
        if (!dryRun) {
            JSONObject change = new JSONObject();
            change.put("documentKey", loaded.document.documentKey);
            change.put("roundId", round.id);
            change.put("action", "create");
            change.put("anchor", question.anchor);
            change.put("text", question.text);
            change.put("type", api(question.type));
            change.put("required", question.required);
            store.saveQuestion(question, change(loaded, "reviewQuestion", change, null, user, tokenId));
            change.put("questionId", question.id);
            syncCompletion(round);
            if (!reopened.isEmpty()) {
                safely(() -> notifier.requiredQuestionAdded(round, question, reopened));
            }
        }
        RoundData data = new RoundData(round, before.nextOpenedAt(), before.members(), after, before.answers());
        JSONObject json = questionJson(question, round, data,
                ReviewStatus.compute(data, store.comments(loaded.document.id)), user.getUserId(), true,
                store.people(peopleIds(data)));
        json.put("reopenedReviewers", people(reopened));
        json.put("dryRun", dryRun);
        return new RoundResult(dryRun ? 200 : 201, json);
    }

    /** Contract 12.6. */
    public JSONObject patchQuestion(User user, Long tokenId, String documentKey, long roundId, long questionId,
            JSONObject body, boolean dryRun) {
        refuseUnknown(body, QUESTION_PATCH_FIELDS);
        Loaded loaded = requireAuthor(user, documentKey);
        RoundRow round = roundOf(loaded, roundId);
        List<RoundRow> rounds = store.rounds(loaded.document.id);
        RoundData before = data(round, rounds);
        QuestionRow stored = null;
        for (QuestionRow candidate : before.questions()) {
            if (candidate.id == questionId) {
                stored = candidate;
            }
        }
        if (stored == null) {
            throw GuideApiException.notFound("That question was not found.");
        }
        if (ReviewRows.Q_WITHDRAWN.equals(stored.state)) {
            throw GuideApiException.invalidState("A withdrawn question cannot be changed.");
        }
        QuestionRow storedQuestion = stored;
        if (body.has("expectedUpdatedAt") && !body.isNull("expectedUpdatedAt")) {
            checkExpected(body, stored.updatedAt, () -> questionFor(loaded, round, storedQuestion.id, user).toString());
        }
        boolean resolving = body.has("state") && body.get("state") instanceof String s
                && "RESOLVED".equalsIgnoreCase(s.trim());
        if (round.finished()) {
            for (String key : body.keySet()) {
                boolean allowed = "resolutionNote".equals(key) || "expectedUpdatedAt".equals(key)
                        || ("state".equals(key) && resolving);
                if (!allowed) {
                    throw GuideApiException.invalidState(
                            "On a superseded or cancelled round a question can only be resolved.");
                }
            }
        }
        LocalDateTime now = now();
        QuestionRow question = stored.copy();
        JSONObject change = new JSONObject();
        boolean content = body.has("text") || body.has("type") || body.has("options") || body.has("allowOther");
        if (content && question.locked()) {
            throw GuideApiException.invalidState("Withdraw this question and ask a new one.");
        }
        if (body.has("text")) {
            String text = questionText(body);
            recordChange(change, "text", question.text, text);
            question.text = text;
        }
        if (body.has("type")) {
            String type = questionType(body);
            recordChange(change, "type", api(question.type), api(type));
            question.type = type;
        }
        if (body.has("options") || body.has("type")) {
            List<Option> options = body.has("options") ? options(body, question.type)
                    : (question.choiceType() ? question.options : List.of());
            if (question.choiceType() && options.isEmpty()) {
                throw GuideApiException.invalidField("options", "A choice question needs 2 to 12 options.");
            }
            if (!options.equals(question.options)) {
                recordChange(change, "options", optionTexts(question.options), optionTexts(options));
            }
            question.options = new ArrayList<>(options);
        }
        if (body.has("allowOther") || body.has("type")) {
            boolean allow = body.has("allowOther") ? allowOther(body, question.type)
                    : question.allowOther && question.choiceType();
            recordChange(change, "allowOther", question.allowOther, allow);
            question.allowOther = allow;
        }
        if (body.has("anchor") || body.has("blockIndex") || body.has("snippet")) {
            String oldAnchor = question.anchor;
            placeQuestion(question, body, false);
            recordChange(change, "anchor", oldAnchor, question.anchor);
        }
        boolean reopensRequirement = false;
        if (body.has("required")) {
            if (!question.open()) {
                throw GuideApiException.invalidState("The required flag can only change on an open question.");
            }
            boolean required = requiredFlag(body);
            if (required && !question.required) {
                reopensRequirement = true;
            }
            recordChange(change, "required", question.required, required);
            question.required = required;
        }
        if (body.has("state")) {
            Object raw = body.get("state");
            String state = raw instanceof String text ? text.trim().toUpperCase(Locale.ROOT) : "";
            switch (state) {
                case "RESOLVED" -> {
                    if (!question.open()) {
                        throw GuideApiException.invalidState("Only an open question can be resolved.");
                    }
                    if (!body.has("resolutionNote") || body.isNull("resolutionNote")) {
                        throw GuideApiException.invalidField("resolutionNote",
                                "A resolution note of 1 to 500 characters is required to resolve a question.");
                    }
                    question.state = ReviewRows.Q_RESOLVED;
                    question.resolvedAt = now;
                    question.resolvedByUserId = user.getUserId();
                    recordChange(change, "state", "open", "resolved");
                }
                case "OPEN" -> {
                    if (!ReviewRows.Q_RESOLVED.equals(question.state)) {
                        throw GuideApiException.invalidState("Only a resolved question can be reopened.");
                    }
                    question.state = ReviewRows.Q_OPEN;
                    question.resolvedAt = null;
                    question.resolvedByUserId = null;
                    recordChange(change, "resolutionNote", question.resolutionNote, null);
                    question.resolutionNote = null;
                    recordChange(change, "state", "resolved", "open");
                    reopensRequirement = reopensRequirement || question.required;
                }
                case "WITHDRAWN" -> {
                    recordChange(change, "state", api(question.state), "withdrawn");
                    question.state = ReviewRows.Q_WITHDRAWN;
                    question.withdrawnAt = now;
                    question.withdrawnByUserId = user.getUserId();
                }
                default -> throw GuideApiException.invalidField("state", "State must be RESOLVED, OPEN, or WITHDRAWN.");
            }
        }
        if (body.has("resolutionNote") && !"OPEN".equalsIgnoreCase(body.optString("state", ""))) {
            if (!ReviewRows.Q_RESOLVED.equals(question.state)) {
                throw GuideApiException.invalidField("resolutionNote",
                        "A resolution note can only be set on a resolved question.");
            }
            String note = boundedText(body, "resolutionNote", MAX_NOTE, false,
                    "Resolution note must be 1 to 500 characters.");
            recordChange(change, "resolutionNote", stored.resolutionNote, note);
            question.resolutionNote = note;
        }
        List<QuestionRow> after = new ArrayList<>();
        for (QuestionRow other : before.questions()) {
            after.add(other.id.equals(question.id) ? question : other);
        }
        List<MemberRow> reopened = reopensRequirement ? reopened(loaded, before, after) : List.of();
        if (!change.isEmpty() && !dryRun) {
            question.updatedAt = now;
            question.updatedByUserId = user.getUserId();
            change.put("documentKey", loaded.document.documentKey);
            change.put("roundId", round.id);
            change.put("questionId", question.id);
            change.put("action", "update");
            store.saveQuestion(question, change(loaded, "reviewQuestion", change, null, user, tokenId));
            if (round.active()) {
                syncCompletion(round);
            }
            if (!reopened.isEmpty()) {
                safely(() -> notifier.requiredQuestionAdded(round, question, reopened));
            }
        }
        RoundData data = new RoundData(round, before.nextOpenedAt(), before.members(), after, before.answers());
        JSONObject json = questionJson(question, round, data,
                ReviewStatus.compute(data, store.comments(loaded.document.id)), user.getUserId(), true,
                store.people(peopleIds(data)));
        json.put("reopenedReviewers", people(reopened));
        json.put("dryRun", dryRun);
        return json;
    }

    /** For the MCP tools: the round a question belongs to, among the guide's rounds. */
    public long questionRoundId(User user, String documentKey, long questionId) {
        Loaded loaded = requireView(user, documentKey);
        for (RoundRow round : store.rounds(loaded.document.id)) {
            for (QuestionRow question : store.questions(round.id)) {
                if (question.id == questionId) {
                    return round.id;
                }
            }
        }
        throw GuideApiException.notFound("That question was not found.");
    }

    /** For the MCP tool: the round to list questions for when none is named (active, else newest). */
    public long defaultRoundId(User user, String documentKey) {
        Loaded loaded = requireView(user, documentKey);
        RoundRow chosen = null;
        for (RoundRow round : store.rounds(loaded.document.id)) {
            if (round.active()) {
                return round.id;
            }
            if (chosen == null || round.number > chosen.number) {
                chosen = round;
            }
        }
        if (chosen == null) {
            throw GuideApiException.notFound("This guide has no review rounds.");
        }
        return chosen.id;
    }

    // ------------------------------------------------------------------
    // Scheduler, comment hooks, and the action queue
    // ------------------------------------------------------------------

    /**
     * One scheduler pass (rounds design Section 3): opens Planned rounds whose start
     * time has come, sends the reminder, moves Open rounds past their close time to
     * Past due, and catches up completion. Idempotent: a missed run catches up.
     */
    public void runDue() {
        LocalDateTime now = now();
        List<RoundRow> planned = new ArrayList<>(store.roundsInStates(List.of(ReviewRows.PLANNED)));
        planned.sort(Comparator.comparingInt((RoundRow r) -> r.number));
        for (RoundRow round : planned) {
            if (round.startsAt.isAfter(now)) {
                continue;
            }
            try {
                List<RoundRow> rounds = store.rounds(round.documentId);
                List<MemberRow> members = store.members(round.id);
                List<RoundRow> others = open(round, rounds, members, now);
                round.updatedAt = now;
                store.saveRound(round, others, members, List.of(), List.of(), null);
                safely(() -> notifier.roundOpened(round, members));
            } catch (RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Could not open review round " + round.id, ex);
            }
        }
        for (RoundRow round : store.roundsInStates(List.of(ReviewRows.OPEN, ReviewRows.PAST_DUE))) {
            try {
                boolean changed = false;
                boolean remind = round.reminderSentAt == null && !round.remindAt.isAfter(now);
                boolean pastDue = ReviewRows.OPEN.equals(round.state) && !round.closesAt.isAfter(now);
                if (remind) {
                    round.reminderSentAt = now;
                    changed = true;
                }
                if (pastDue) {
                    round.state = ReviewRows.PAST_DUE;
                    round.summarySentAt = now;
                    changed = true;
                }
                if (changed) {
                    round.updatedAt = now;
                    store.saveRound(round, List.of(), List.of(), List.of(), List.of(), null);
                    if (remind) {
                        safely(() -> notifier.reminderDue(round));
                    }
                    if (pastDue) {
                        safely(() -> notifier.roundPastDue(round));
                    }
                }
                syncCompletion(round);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Could not update review round " + round.id, ex);
            }
        }
        safely(notifier::sweep);
    }

    /** Contract 11.1: a comment posted while Invited accepts the round. Never blocks the comment. */
    @Override
    public void commentPosted(User user, long documentId) {
        try {
            for (RoundRow round : store.rounds(documentId)) {
                if (!round.active()) {
                    continue;
                }
                MemberRow member = memberOf(round, user);
                if (member != null && member.needsConfirmation && member.confirmedAt == null
                        && member.declinedRoundAt == null) {
                    DocumentRow document = store.documentById(documentId);
                    TopicRow topic = document == null ? null : store.topic(document.topicId);
                    accept(member, topic, user, now(), false);
                }
            }
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not record a review round acceptance", ex);
        }
    }

    /** A comment was withdrawn or deleted: a review summary may no longer complete a review. */
    @Override
    public void commentsChanged(long documentId) {
        try {
            for (RoundRow round : store.rounds(documentId)) {
                if (round.active()) {
                    syncCompletion(round);
                }
            }
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not update review completion", ex);
        }
    }

    /** One open review or author action for the action queue. */
    public record QueueItem(RoundRow round, DocumentRow document, TopicRow topic, long userId, boolean author,
            int openSummaries) {
    }

    /**
     * The user's open reviews (Invited, Not started, or Started on an active round)
     * and their round-author actions (a past-due round with open overall reviews),
     * for {@code ReviewUserActionSource}. Cheap when the user has none.
     */
    public List<QueueItem> queueFor(long userId) {
        Set<Long> roundIds = new LinkedHashSet<>(store.activeRoundIdsForMember(userId));
        roundIds.addAll(store.activeRoundIdsForAuthor(userId));
        List<QueueItem> items = new ArrayList<>();
        for (Long roundId : roundIds) {
            RoundRow round = store.round(roundId);
            if (round != null && round.active()) {
                items.addAll(queueItems(round, userId));
            }
        }
        return items;
    }

    /** Every open review and author action across active rounds, for the daily digest. */
    public List<QueueItem> queueForAll() {
        List<QueueItem> items = new ArrayList<>();
        for (RoundRow round : store.roundsInStates(List.of(ReviewRows.OPEN, ReviewRows.PAST_DUE))) {
            items.addAll(queueItems(round, null));
        }
        return items;
    }

    /** True when the user is on the round's roster or is its author: they may hold queue state on it. */
    public boolean involved(long roundId, long userId, boolean author) {
        RoundRow round = store.round(roundId);
        if (round == null) {
            return false;
        }
        if (author) {
            return round.authorUserId == userId;
        }
        for (MemberRow member : store.members(roundId)) {
            if (member.userId == userId) {
                return true;
            }
        }
        return false;
    }

    private List<QueueItem> queueItems(RoundRow round, Long onlyUser) {
        DocumentRow document = store.documentById(round.documentId);
        TopicRow topic = document == null ? null : store.topic(document.topicId);
        if (document == null || topic == null) {
            return List.of();
        }
        RoundData data = data(round, store.rounds(round.documentId));
        List<CommentRow> comments = store.comments(round.documentId);
        Map<Long, ReviewStatus.Reviewer> statuses = ReviewStatus.compute(data, comments);
        List<QueueItem> items = new ArrayList<>();
        for (ReviewStatus.Reviewer reviewer : statuses.values()) {
            if (reviewer.open() && (onlyUser == null || onlyUser == reviewer.member.userId)) {
                items.add(new QueueItem(round, document, topic, reviewer.member.userId, false, 0));
            }
        }
        if (ReviewRows.PAST_DUE.equals(round.state) && (onlyUser == null || onlyUser == round.authorUserId)) {
            int open = openSummaries(round, comments);
            if (open > 0) {
                items.add(new QueueItem(round, document, topic, round.authorUserId, true, open));
            }
        }
        return items;
    }

    /**
     * Keeps {@code completed_at} in step with the computed status (contract 11.1):
     * set when a reviewer becomes Complete (and the round author is told), cleared
     * when they stop being Complete. Only active rounds change.
     */
    void syncCompletion(RoundRow round) {
        if (!round.active()) {
            return;
        }
        RoundData data = data(round, store.rounds(round.documentId));
        Map<Long, ReviewStatus.Reviewer> statuses = ReviewStatus.compute(data, store.comments(round.documentId));
        LocalDateTime now = now();
        List<MemberRow> changed = new ArrayList<>();
        List<MemberRow> completed = new ArrayList<>();
        for (ReviewStatus.Reviewer reviewer : statuses.values()) {
            MemberRow member = reviewer.member;
            boolean complete = ReviewStatus.COMPLETE.equals(reviewer.status);
            if (complete && member.completedAt == null) {
                member.completedAt = now;
                member.updatedAt = now;
                changed.add(member);
                completed.add(member);
            } else if (!complete && member.completedAt != null) {
                member.completedAt = null;
                member.updatedAt = now;
                changed.add(member);
            }
        }
        if (!changed.isEmpty()) {
            store.saveMembers(changed);
        }
        for (MemberRow member : completed) {
            safely(() -> notifier.reviewComplete(round, member));
        }
    }

    // ------------------------------------------------------------------
    // JSON
    // ------------------------------------------------------------------

    private Object reviewJson(Loaded loaded, User user, String pageLabel) {
        List<RoundRow> rounds = store.rounds(loaded.document.id);
        RoundRow round = null;
        for (RoundRow candidate : rounds) {
            if (candidate.active()) {
                round = candidate;
            }
        }
        if (round == null) {
            return JSONObject.NULL;
        }
        RoundData data = data(round, rounds);
        ReviewStatus.Reviewer me = ReviewStatus.compute(data, store.comments(loaded.document.id)).get(user.getUserId());
        if (me == null) {
            return JSONObject.NULL;
        }
        Map<Long, Person> people = store.people(List.of(round.authorUserId));
        JSONObject json = new JSONObject();
        json.put("roundId", round.id);
        json.put("roundNumber", round.number);
        json.put("label", round.label);
        json.put("labelUrl", labelUrl(loaded.document, round.label));
        json.put("state", round.state);
        json.put("startsAt", ApiTime.format(round.startsAt));
        json.put("remindAt", ApiTime.format(round.remindAt));
        json.put("closesAt", ApiTime.format(round.closesAt));
        json.put("focus", round.focus == null ? JSONObject.NULL : round.focus);
        json.put("roundAuthor", GuideResponses.person(people.get(round.authorUserId)));
        json.put("status", me.status);
        json.put("completedAfterClose", me.completedAfterClose(round));
        json.put("commentCount", me.commentCount);
        json.put("summaryCommentId", me.summary == null ? JSONObject.NULL : me.summary.id);
        json.put("optedOutOfFuture", store.optOuts(loaded.topic.id).containsKey(user.getUserId()));
        json.put("pageLabel", pageLabel == null ? JSONObject.NULL : pageLabel);
        json.put("onRoundLabel", pageLabel != null && pageLabel.equals(round.label));
        ReviewStatus.QuestionCounts counts = ReviewStatus.questionCounts(data.questions());
        JSONObject questions = new JSONObject();
        questions.put("total", counts.total());
        questions.put("required", counts.required());
        questions.put("answered", me.answered);
        questions.put("requiredAnswered", me.requiredAnswered);
        json.put("questions", questions);
        json.put("missingRequiredQuestionIds", new JSONArray(me.missingRequired));
        return json;
    }

    private JSONObject roundJson(Loaded loaded, RoundData data, List<CommentRow> comments,
            Map<Long, LocalDateTime> optOuts, Map<Long, String> pending) {
        RoundRow round = data.round();
        return roundJson(loaded, data, comments, optOuts, pending,
                round.id == null ? List.of() : store.sources(round.id));
    }

    private JSONObject roundJson(Loaded loaded, RoundData data, List<CommentRow> comments,
            Map<Long, LocalDateTime> optOuts, Map<Long, String> pending, List<SourceRow> sources) {
        RoundRow round = data.round();
        Map<Long, ReviewStatus.Reviewer> statuses = ReviewStatus.compute(data, comments);
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(round.authorUserId);
        ids.add(round.createdByUserId);
        for (MemberRow member : data.members()) {
            ids.add(member.userId);
            ids.add(member.addedByUserId);
        }
        Map<Long, Person> people = store.people(ids);
        JSONObject json = new JSONObject();
        json.put("roundId", round.id == null ? JSONObject.NULL : round.id);
        json.put("roundNumber", round.number);
        json.put("label", round.label);
        json.put("state", round.state);
        json.put("startsAt", ApiTime.format(round.startsAt));
        json.put("remindAt", ApiTime.format(round.remindAt));
        json.put("closesAt", ApiTime.format(round.closesAt));
        json.put("focus", round.focus == null ? JSONObject.NULL : round.focus);
        json.put("confirmMode", api(round.confirmMode));
        json.put("roundAuthor", GuideResponses.person(people.get(round.authorUserId)));
        json.put("openedAt", time(round.openedAt));
        json.put("supersededAt", time(round.supersededAt));
        json.put("cancelledAt", time(round.cancelledAt));
        json.put("createdBy", GuideResponses.person(people.get(round.createdByUserId)));
        json.put("updatedAt", time(round.updatedAt));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String key : List.of("reviewers", "invited", "notStarted", "started", "complete", "notThisRound",
                "comments")) {
            counts.put(key, 0);
        }
        JSONArray reviewers = new JSONArray();
        for (ReviewStatus.Reviewer reviewer : statuses.values()) {
            MemberRow member = reviewer.member;
            counts.merge("reviewers", 1, Integer::sum);
            counts.merge(countKey(reviewer.status), 1, Integer::sum);
            counts.merge("comments", reviewer.commentCount, Integer::sum);
            JSONObject row = new JSONObject();
            row.put("user", personJson(member.userId, people, pending));
            row.put("status", reviewer.status);
            row.put("completedAfterClose", reviewer.completedAfterClose(round));
            row.put("commentCount", reviewer.commentCount);
            row.put("lastActivityAt", time(reviewer.lastActivityAt));
            row.put("summaryCommentId", reviewer.summary == null ? JSONObject.NULL : reviewer.summary.id);
            row.put("answered", reviewer.answered);
            row.put("requiredAnswered", reviewer.requiredAnswered);
            row.put("missingRequiredQuestionIds", new JSONArray(reviewer.missingRequired));
            row.put("needsConfirmation", member.needsConfirmation);
            row.put("invitedAt", time(member.invitedAt));
            row.put("confirmedAt", time(member.confirmedAt));
            row.put("declinedRoundAt", time(member.declinedRoundAt));
            row.put("optedOutOfFuture", optOuts.containsKey(member.userId));
            row.put("carriedForward", member.carriedFromMemberId != null);
            row.put("addedBy", GuideResponses.person(people.get(member.addedByUserId)));
            reviewers.put(row);
        }
        ReviewStatus.QuestionCounts questionCounts = ReviewStatus.questionCounts(data.questions());
        JSONObject countJson = new JSONObject();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            countJson.put(entry.getKey(), entry.getValue());
        }
        countJson.put("openSummaries", openSummaries(round, comments));
        countJson.put("questions", questionCounts.total());
        countJson.put("requiredQuestions", questionCounts.required());
        countJson.put("resolvedQuestions", questionCounts.resolved());
        json.put("counts", countJson);
        json.put("reviewers", reviewers);
        json.put("smallGroups", sourcesJson(sources));
        return json;
    }

    private JSONObject questionFor(Loaded loaded, RoundRow round, long questionId, User user) {
        RoundData data = data(round, store.rounds(loaded.document.id));
        Map<Long, ReviewStatus.Reviewer> statuses = ReviewStatus.compute(data, store.comments(loaded.document.id));
        for (QuestionRow question : data.questions()) {
            if (question.id == questionId) {
                return questionJson(question, round, data, statuses, user.getUserId(), loaded.canEdit,
                        store.people(peopleIds(data)));
            }
        }
        throw GuideApiException.notFound("That question was not found.");
    }

    private JSONObject questionJson(QuestionRow question, RoundRow round, RoundData data,
            Map<Long, ReviewStatus.Reviewer> statuses, long viewerId, boolean author, Map<Long, Person> people) {
        JSONObject json = new JSONObject();
        json.put("questionId", question.id == null ? JSONObject.NULL : question.id);
        json.put("roundId", round.id);
        json.put("roundNumber", round.number);
        json.put("anchor", question.anchor);
        json.put("blockIndex", question.blockIndex == null ? JSONObject.NULL : question.blockIndex);
        json.put("snippet", question.snippet == null ? JSONObject.NULL : question.snippet);
        json.put("text", question.text);
        json.put("type", api(question.type));
        JSONArray options = new JSONArray();
        for (Option option : displayOptions(question)) {
            options.put(new JSONObject().put("key", option.key()).put("text", option.text()));
        }
        json.put("options", options);
        json.put("allowOther", question.allowOther);
        json.put("required", question.required);
        json.put("state", question.state);
        json.put("locked", question.locked());
        json.put("resolutionNote", question.resolutionNote == null ? JSONObject.NULL : question.resolutionNote);
        json.put("resolvedAt", time(question.resolvedAt));
        json.put("resolvedBy", question.resolvedByUserId == null
                ? JSONObject.NULL : GuideResponses.person(people.get(question.resolvedByUserId)));
        json.put("copiedFromQuestionId",
                question.copiedFromQuestionId == null ? JSONObject.NULL : question.copiedFromQuestionId);
        json.put("createdBy", GuideResponses.person(people.get(question.createdByUserId)));
        json.put("createdAt", time(question.createdAt));
        json.put("updatedAt", time(question.updatedAt));
        List<AnswerRow> answers = new ArrayList<>();
        AnswerRow mine = null;
        for (AnswerRow answer : data.answers()) {
            if (question.id != null && answer.questionId == question.id && statuses.containsKey(answer.userId)) {
                answers.add(answer);
                if (answer.userId == viewerId) {
                    mine = answer;
                }
            }
        }
        answers.sort(Comparator.comparing((AnswerRow a) -> a.createdAt).thenComparing(a -> a.id));
        json.put("myAnswer", mine == null ? JSONObject.NULL : answerJson(mine, null));
        boolean visible = author || mine != null;
        json.put("answersVisible", visible);
        if (!visible) {
            json.put("tally", JSONObject.NULL);
            json.put("answers", JSONObject.NULL);
            json.put("notAnsweredBy", JSONObject.NULL);
            return json;
        }
        Set<Long> answered = new HashSet<>();
        Map<String, Integer> choiceCounts = new LinkedHashMap<>();
        if (!question.textType()) {
            for (Option option : displayOptions(question)) {
                choiceCounts.put(option.key(), 0);
            }
            if (question.allowOther) {
                choiceCounts.put(OTHER, 0);
            }
        }
        JSONArray answerJson = new JSONArray();
        for (AnswerRow answer : answers) {
            answered.add(answer.userId);
            for (String key : answer.choices) {
                choiceCounts.merge(key, 1, Integer::sum);
            }
            answerJson.put(answerJson(answer, GuideResponses.person(people.get(answer.userId))));
        }
        JSONArray notAnsweredBy = new JSONArray();
        int notAnswered = 0;
        for (ReviewStatus.Reviewer reviewer : statuses.values()) {
            if (!ReviewStatus.NOT_THIS_ROUND.equals(reviewer.status) && !answered.contains(reviewer.member.userId)) {
                notAnswered++;
                notAnsweredBy.put(GuideResponses.person(people.get(reviewer.member.userId)));
            }
        }
        JSONObject tally = new JSONObject();
        tally.put("answered", answers.size());
        tally.put("notAnswered", notAnswered);
        JSONArray choices = new JSONArray();
        for (Map.Entry<String, Integer> entry : choiceCounts.entrySet()) {
            choices.put(new JSONObject().put("key", entry.getKey()).put("count", entry.getValue()));
        }
        tally.put("choices", choices);
        json.put("tally", tally);
        json.put("answers", answerJson);
        json.put("notAnsweredBy", author ? notAnsweredBy : JSONObject.NULL);
        return json;
    }

    private static JSONObject answerJson(AnswerRow answer, JSONObject user) {
        JSONObject json = new JSONObject();
        if (user != null) {
            json.put("user", user);
        }
        json.put("choices", new JSONArray(answer.choices));
        json.put("otherText", answer.otherText == null ? JSONObject.NULL : answer.otherText);
        json.put("text", answer.text == null ? JSONObject.NULL : answer.text);
        json.put("note", answer.note == null ? JSONObject.NULL : answer.note);
        json.put("answeredAt", time(answer.createdAt));
        json.put("updatedAt", time(answer.updatedAt));
        return json;
    }

    private static List<Option> displayOptions(QuestionRow question) {
        if (ReviewRows.YES_NO.equals(question.type)) {
            return List.of(new Option("yes", "Yes"), new Option("no", "No"));
        }
        return question.options;
    }

    private JSONArray people(List<MemberRow> members) {
        List<Long> ids = members.stream().map(m -> m.userId).toList();
        Map<Long, Person> people = store.people(ids);
        JSONArray array = new JSONArray();
        for (Long id : ids) {
            array.put(GuideResponses.person(people.get(id)));
        }
        return array;
    }

    /** A user object; a person invited by email in a dry run has no account yet (negative id). */
    private static JSONObject personJson(long userId, Map<Long, Person> people, Map<Long, String> pending) {
        if (userId < 0) {
            JSONObject json = new JSONObject();
            json.put("userId", JSONObject.NULL);
            json.put("displayName", pending.getOrDefault(userId, ""));
            json.put("organization", JSONObject.NULL);
            return json;
        }
        return GuideResponses.person(people.get(userId));
    }

    private static String countKey(String status) {
        return switch (status) {
            case ReviewStatus.INVITED -> "invited";
            case ReviewStatus.NOT_STARTED -> "notStarted";
            case ReviewStatus.STARTED -> "started";
            case ReviewStatus.COMPLETE -> "complete";
            default -> "notThisRound";
        };
    }

    private static int openSummaries(RoundRow round, List<CommentRow> comments) {
        int open = 0;
        for (CommentRow row : comments) {
            if (round.id != null && round.id.equals(row.reviewRoundId) && !row.deleted() && "OPEN".equals(row.state)) {
                open++;
            }
        }
        return open;
    }

    /** {@code labelUrl} of 11.2: the hosted view, else the registered URL, else {@code /guide/open}. */
    private String labelUrl(DocumentRow document, String label) {
        String base = store.publicBaseUrl();
        GuideLabels.Facts facts = store.labelFacts(document.id);
        if (GuideHtmlRules.HUB.equals(document.hosting) && facts.uploads.containsKey(label) && base != null) {
            return base + "/guide/view/" + document.documentKey + "/" + label + "/";
        }
        for (UrlBinding binding : document.urls) {
            if (label.equals(binding.label)) {
                return binding.url;
            }
        }
        return (base == null ? "" : base) + "/guide/open?doc=" + document.documentKey + "&label="
                + URLEncoder.encode(label, StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------
    // Rounds: opening, roster, signals
    // ------------------------------------------------------------------

    /**
     * Opens the round now: the guide's active round, if any, is superseded and
     * returned so it is saved in the same transaction. Members who must confirm are
     * marked invited.
     */
    private List<RoundRow> open(RoundRow round, List<RoundRow> rounds, List<MemberRow> members, LocalDateTime now) {
        List<RoundRow> superseded = new ArrayList<>();
        for (RoundRow other : rounds) {
            if (other.active() && (round.id == null || !other.id.equals(round.id))) {
                other.state = ReviewRows.SUPERSEDED;
                other.supersededAt = now;
                other.updatedAt = now;
                superseded.add(other);
            }
        }
        round.state = round.closesAt.isAfter(now) ? ReviewRows.OPEN : ReviewRows.PAST_DUE;
        round.openedAt = now;
        if (!round.remindAt.isAfter(now)) {
            round.reminderSentAt = now;
        }
        for (MemberRow member : members) {
            if (member.needsConfirmation && member.invitedAt == null) {
                member.invitedAt = now;
                member.updatedAt = now;
            }
        }
        return superseded;
    }

    /** The guide's newest round before {@code round} (or overall) that was not cancelled. */
    private static RoundRow previousRound(List<RoundRow> rounds, RoundRow round) {
        RoundRow previous = null;
        for (RoundRow other : rounds) {
            if (ReviewRows.CANCELLED.equals(other.state) || ReviewRows.PLANNED.equals(other.state)) {
                continue;
            }
            if (round != null && other.number >= round.number) {
                continue;
            }
            if (previous == null || other.number > previous.number) {
                previous = other;
            }
        }
        return previous;
    }

    private record Candidate(User user, String email, long userIdHint, boolean fromSmallGroup) {
        Candidate(User user, String email, long userIdHint) {
            this(user, email, userIdHint, false);
        }
    }

    private static final class Roster {
        final List<Candidate> admitted = new ArrayList<>();
        final Set<Long> users = new HashSet<>();
        final JSONArray skipped = new JSONArray();
        final Map<Long, String> pending = new HashMap<>();
        /** People added through a Small Group: they start Not started (Small Group design 6.1). */
        final Set<Long> preconfirmed = new HashSet<>();
        final Set<String> skippedKeys = new HashSet<>();
        long nextPending = -1;
    }

    private List<Candidate> candidates(JSONObject body, String field, boolean dryRun) {
        Object raw = body.get(field);
        if (!(raw instanceof JSONArray array)) {
            throw GuideApiException.invalidField(field, field + " must be a list of {userId} or {email} entries.");
        }
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            if (!(array.get(i) instanceof JSONObject entry)) {
                throw GuideApiException.invalidField(field, "Each reviewer needs a userId or an email.");
            }
            if (entry.has("userId") && !entry.isNull("userId")) {
                long userId = positiveLong(entry.get("userId"), field);
                candidates.add(new Candidate(store.user(userId), null, userId));
            } else if (entry.has("email") && entry.get("email") instanceof String email && !email.isBlank()) {
                String trimmed = email.trim();
                if (!EMAIL.matcher(trimmed).matches() || trimmed.length() > 254) {
                    throw GuideApiException.invalidField(field, "\"" + trimmed + "\" is not an email address.");
                }
                User existing = store.accountByEmail(trimmed);
                candidates.add(new Candidate(existing, trimmed, existing == null ? 0 : existing.getUserId()));
            } else {
                throw GuideApiException.invalidField(field, "Each reviewer needs a userId or an email.");
            }
        }
        return candidates;
    }

    /** Adds a candidate to the roster, or lists them in {@code skipped} (contract 11.6, rounds design 4.0.2). */
    private void admit(Loaded loaded, User caller, Roster roster, Candidate candidate, boolean grant, boolean dryRun) {
        User person = candidate.user();
        if (person == null && candidate.email() == null) {
            JSONObject skip = new JSONObject();
            skip.put("userId", candidate.userIdHint());
            skip.put("displayName", "");
            skip.put("reason", "unknown_user");
            roster.skipped.put(skip);
            return;
        }
        if (GuideAudience.groupOnly(loaded.document) && person == null && candidate.fromSmallGroup() && !dryRun) {
            // A participant on the roster by email only: make the account first, so the
            // group-only check below can find them as a reader.
            person = store.createAccount(candidate.email());
        }
        boolean previewParticipant = person == null && candidate.fromSmallGroup() && dryRun;
        if (GuideAudience.groupOnly(loaded.document) && !previewParticipant
                && (person == null || !canRead(person, loaded.topic, loaded.document))) {
            // A group-only guide (Small Group design 3.3): only its readers can review it.
            JSONObject skip = new JSONObject();
            skip.put("userId", person == null ? JSONObject.NULL : person.getUserId());
            skip.put("displayName", person == null ? candidate.email() : displayName(person));
            skip.put("reason", "not_in_group");
            roster.skipped.put(skip);
            return;
        }
        if (person == null && !dryRun) {
            person = store.createAccount(candidate.email());
            if (person == null) {
                throw GuideApiException.invalidField("reviewers", "\"" + candidate.email() + "\" cannot be invited.");
            }
        }
        boolean member = person == null
                ? !"PRIVATE".equals(loaded.topic.visibility)
                : store.canView(person, loaded.topic);
        if (!member) {
            if (grant && store.canAdministerSpace(caller, loaded.topic)) {
                if (!dryRun) {
                    store.grantSpaceAccess(loaded.topic, person, caller);
                }
            } else {
                JSONObject skip = new JSONObject();
                skip.put("userId", person == null ? JSONObject.NULL : person.getUserId());
                skip.put("displayName", person == null ? candidate.email() : displayName(person));
                skip.put("reason", "not_space_member");
                roster.skipped.put(skip);
                return;
            }
        }
        long userId;
        if (person == null) {
            userId = roster.nextPending--;
            roster.pending.put(userId, candidate.email());
        } else {
            userId = person.getUserId();
        }
        if (roster.users.add(userId)) {
            roster.admitted.add(new Candidate(person, candidate.email(), userId));
        }
        if (candidate.fromSmallGroup()) {
            roster.preconfirmed.add(userId);
        }
    }

    // ------------------------------------------------------------------
    // Reviewers from a Small Group (Small Group design, Section 6)
    // ------------------------------------------------------------------

    /** The Small Groups the caller can add reviewers from, for the round setup page. */
    public List<SmallGroupRow> smallGroupChoices(User user, String documentKey) {
        Loaded loaded = requireAuthor(user, documentKey);
        return store.smallGroupChoices(user, loaded.topic, loaded.document.id);
    }

    /**
     * Admits the active participants of each Small Group audience in {@code field}
     * ({@code [{smallGroupId, level}]}, level group, reviewer or both) and returns the
     * audiences the round did not have yet. People who removed themselves from future
     * review rounds on the topic are not added: they are listed in {@code skipped}.
     */
    private List<SourceRow> fromSmallGroups(Loaded loaded, User caller, JSONObject body, String field,
            List<SourceRow> existing, Roster roster, boolean grant, boolean dryRun, LocalDateTime now) {
        if (!body.has(field) || body.isNull(field)) {
            return List.of();
        }
        if (!(body.get(field) instanceof JSONArray array)) {
            throw GuideApiException.invalidField(field, field + " must be a list of {smallGroupId, level} entries.");
        }
        if (array.isEmpty()) {
            return List.of();
        }
        Map<Long, SmallGroupRow> choices = new LinkedHashMap<>();
        for (SmallGroupRow group : store.smallGroupChoices(caller, loaded.topic, loaded.document.id)) {
            choices.put(group.id(), group);
        }
        Map<Long, LocalDateTime> optOuts = store.optOuts(loaded.topic.id);
        List<SourceRow> added = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            if (!(array.get(i) instanceof JSONObject entry) || !entry.has("smallGroupId")) {
                throw GuideApiException.invalidField(field, "Each entry needs a smallGroupId and a level.");
            }
            long groupId = positiveLong(entry.get("smallGroupId"), field);
            String level = sourceLevel(entry.opt("level"), field);
            SmallGroupRow group = choices.get(groupId);
            if (group == null) {
                throw GuideApiException.invalidField(field,
                        "Small Group " + groupId + " was not found, or you cannot add reviewers from it.");
            }
            for (GroupPersonCandidate person : groupPeople(group, level)) {
                Long userId = person.user() == null ? null : person.user().getUserId();
                if (userId != null && optOuts.containsKey(userId)) {
                    skip(roster, userId, displayName(person.user()), "opted_out_future");
                    continue;
                }
                admit(loaded, caller, roster, new Candidate(person.user(), person.email(),
                        userId == null ? 0 : userId, true), grant, dryRun);
            }
            // An audience already covered (the same level, or Both) is not recorded again.
            boolean known = existing.stream().anyMatch(s -> s.smallGroupId == groupId && s.matches(level))
                    || added.stream().anyMatch(s -> s.smallGroupId == groupId && s.matches(level));
            if (!known) {
                SourceRow source = new SourceRow();
                source.smallGroupId = groupId;
                source.level = level;
                source.addedByUserId = caller.getUserId();
                source.createdAt = now;
                added.add(source);
            }
        }
        return added;
    }

    private record GroupPersonCandidate(User user, String email) {
    }

    /** The group's active participants at the level, with their accounts where they have one. */
    private List<GroupPersonCandidate> groupPeople(SmallGroupRow group, String level) {
        List<GroupPersonCandidate> people = new ArrayList<>();
        for (ReviewRows.GroupPerson person : group.people()) {
            if (!ReviewRows.LEVEL_BOTH.equals(level) && !level.equals(person.level())) {
                continue;
            }
            User account = person.userId() != null ? store.user(person.userId())
                    : person.email() == null ? null : store.accountByEmail(person.email());
            if (account == null && (person.email() == null || person.email().isBlank())) {
                continue;
            }
            people.add(new GroupPersonCandidate(account, account == null ? person.email() : null));
        }
        return people;
    }

    private static void skip(Roster roster, Long userId, String displayName, String reason) {
        String key = (userId == null ? displayName : userId.toString()) + "|" + reason;
        if (!roster.skippedKeys.add(key)) {
            return;
        }
        JSONObject skip = new JSONObject();
        skip.put("userId", userId == null ? JSONObject.NULL : userId);
        skip.put("displayName", displayName == null ? "" : displayName);
        skip.put("reason", reason);
        roster.skipped.put(skip);
    }

    private static String sourceLevel(Object raw, String field) {
        String text = raw instanceof String value ? value.trim().toUpperCase(Locale.ROOT) : "";
        return switch (text) {
            case "GROUP" -> ReviewRows.LEVEL_GROUP;
            case "REVIEWER", "REVIEWERS" -> ReviewRows.LEVEL_REVIEWER;
            case "BOTH" -> ReviewRows.LEVEL_BOTH;
            default -> throw GuideApiException.invalidField(field, "level must be group, reviewer, or both.");
        };
    }

    private JSONArray sourcesChange(List<SourceRow> sources) {
        JSONArray array = new JSONArray();
        for (SourceRow source : sources) {
            array.put(new JSONObject().put("smallGroupId", source.smallGroupId).put("level", api(source.level)));
        }
        return array;
    }

    /**
     * The accounts of the active participants the round's audiences cover, without
     * anyone who opted out of the topic's review rounds. Someone a champion adds by
     * hand who is in one of them was already a yes to reviewing (Small Group design 6.1).
     */
    private Set<Long> audienceUserIds(List<SourceRow> sources, Map<Long, LocalDateTime> optOuts) {
        Set<Long> ids = new HashSet<>();
        for (SourceRow source : sources) {
            SmallGroupRow group = store.smallGroup(source.smallGroupId);
            if (group == null) {
                continue;
            }
            for (GroupPersonCandidate person : groupPeople(group, source.level)) {
                if (person.user() != null && !optOuts.containsKey(person.user().getUserId())) {
                    ids.add(person.user().getUserId());
                }
            }
        }
        return ids;
    }

    /** A review round a Small Group participant was added to when they joined. */
    public record JoinedRound(long roundId, int roundNumber, String topicName, String label) {
    }

    /**
     * Small Group design 6.3: a person who joins a Small Group (or moves to a level)
     * is added to the planned, open and past-due rounds drawn from the group at that
     * level, as Not started, with the round-open notice when the round is open.
     * Someone who opted out of the topic's review rounds, would need space access, or
     * cannot read a group-only guide is not added; the round page lists them for the
     * champion ({@link #groupGaps}). Never throws: a failure is logged.
     */
    public List<JoinedRound> participantJoined(User actor, long smallGroupId, Long userId, String email,
            String level) {
        List<JoinedRound> joined = new ArrayList<>();
        try {
            Map<Long, List<SourceRow>> byRound = new LinkedHashMap<>();
            for (SourceRow source : store.sourcesForGroup(smallGroupId)) {
                if (source.matches(level)) {
                    byRound.computeIfAbsent(source.roundId, key -> new ArrayList<>()).add(source);
                }
            }
            if (byRound.isEmpty()) {
                return joined;
            }
            User person = userId != null ? store.user(userId)
                    : email == null || email.isBlank() ? null : store.accountByEmail(email);
            if (person == null && email != null && !email.isBlank()) {
                person = store.createAccount(email);
            }
            if (person == null || person.getUserId() == null) {
                return joined;
            }
            LocalDateTime now = now();
            for (Map.Entry<Long, List<SourceRow>> entry : byRound.entrySet()) {
                JoinedRound added = joinRound(actor, person, entry.getKey(), entry.getValue().get(0), now);
                if (added != null) {
                    joined.add(added);
                }
            }
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not add a Small Group " + smallGroupId + " participant to its rounds", ex);
        }
        return joined;
    }

    private JoinedRound joinRound(User actor, User person, long roundId, SourceRow source, LocalDateTime now) {
        RoundRow round = store.round(roundId);
        if (round == null || !(ReviewRows.PLANNED.equals(round.state) || round.active())) {
            return null;
        }
        DocumentRow document = store.documentById(round.documentId);
        TopicRow topic = document == null ? null : store.topic(document.topicId);
        if (document == null || topic == null || !document.active) {
            return null;
        }
        long personId = person.getUserId();
        if (store.members(roundId).stream().anyMatch(m -> m.userId == personId)
                || store.optOuts(topic.id).containsKey(personId)
                || !canRead(person, topic, document)) {
            return null;
        }
        MemberRow member = new MemberRow();
        member.roundId = roundId;
        member.userId = personId;
        member.addedByUserId = source.addedByUserId;
        member.needsConfirmation = false;
        member.createdAt = now;
        member.updatedAt = now;
        JSONObject detail = new JSONObject();
        detail.put("documentKey", document.documentKey);
        detail.put("roundId", roundId);
        detail.put("action", "update");
        detail.put("addReviewers", new JSONArray().put(personId));
        detail.put("joinedSmallGroupId", source.smallGroupId);
        Long changedBy = actor != null && actor.getUserId() != null ? actor.getUserId() : source.addedByUserId;
        store.saveRound(round, List.of(), List.of(member), List.of(), List.of(),
                new Change(new JSONObject().put("reviewRound", detail), topic.id, changedBy, null, "WEB"));
        if (round.active()) {
            safely(() -> notifier.reviewersAdded(round, List.of(member)));
        }
        return new JoinedRound(roundId, round.number, topic.name, round.label);
    }

    /** Someone in a round's Small Group audience who is not on the round, and why (Small Group design 6.3). */
    public record GroupGap(long userId, String displayName, String groupName, String reason) {
    }

    /**
     * People in the round's Small Group audiences who are not on its roster because
     * they opted out of the topic's review rounds ({@code opted_out_future}), need
     * access to the topic's private space ({@code not_space_member}), or cannot read
     * a group-only guide ({@code not_in_group}). Someone a champion removed by hand
     * is not listed. Empty once the round is over.
     */
    public List<GroupGap> groupGaps(User user, String documentKey, long roundId) {
        Loaded loaded = requireAuthor(user, documentKey);
        RoundRow round = roundOf(loaded, roundId);
        if (round.finished()) {
            return List.of();
        }
        List<SourceRow> sources = store.sources(roundId);
        if (sources.isEmpty()) {
            return List.of();
        }
        Set<Long> onRound = new HashSet<>();
        for (MemberRow member : store.members(roundId)) {
            onRound.add(member.userId);
        }
        Map<Long, LocalDateTime> optOuts = store.optOuts(loaded.topic.id);
        Map<Long, GroupGap> gaps = new LinkedHashMap<>();
        for (SourceRow source : sources) {
            SmallGroupRow group = store.smallGroup(source.smallGroupId);
            if (group == null) {
                continue;
            }
            for (GroupPersonCandidate person : groupPeople(group, source.level)) {
                User account = person.user();
                if (account == null || onRound.contains(account.getUserId())
                        || gaps.containsKey(account.getUserId())) {
                    continue;
                }
                String reason = null;
                if (optOuts.containsKey(account.getUserId())) {
                    reason = "opted_out_future";
                } else if (GuideAudience.groupOnly(loaded.document)
                        && !canRead(account, loaded.topic, loaded.document)) {
                    reason = "not_in_group";
                } else if (!store.canView(account, loaded.topic)) {
                    reason = "not_space_member";
                }
                if (reason != null) {
                    gaps.put(account.getUserId(),
                            new GroupGap(account.getUserId(), displayName(account), group.name(), reason));
                }
            }
        }
        return new ArrayList<>(gaps.values());
    }

    /**
     * Each reviewer's status label in a round (Invited, Not started, Started,
     * Complete, Not this round), by user id. No access check: for staff pages such
     * as Small Group Coverage. Empty for an unknown round.
     */
    public Map<Long, String> statusLabels(long roundId) {
        RoundRow round = store.round(roundId);
        if (round == null) {
            return Map.of();
        }
        List<RoundRow> rounds = store.rounds(round.documentId);
        Map<Long, String> labels = new HashMap<>();
        for (Map.Entry<Long, ReviewStatus.Reviewer> entry
                : ReviewStatus.compute(data(round, rounds), store.comments(round.documentId)).entrySet()) {
            ReviewStatus.Reviewer reviewer = entry.getValue();
            labels.put(entry.getKey(), ReviewTimes.statusLabel(reviewer.status, reviewer.completedAfterClose(round)));
        }
        return labels;
    }

    /** True when the user may grant access to the topic's private space. */
    public boolean canGrantSpaceAccess(User user, String documentKey) {
        Loaded loaded = requireAuthor(user, documentKey);
        return "PRIVATE".equals(loaded.topic.visibility) && store.canAdministerSpace(user, loaded.topic);
    }

    private JSONArray sourcesJson(List<SourceRow> sources) {
        JSONArray array = new JSONArray();
        if (sources.isEmpty()) {
            return array;
        }
        Map<Long, String> names = store.smallGroupNames(sources.stream().map(s -> s.smallGroupId).toList());
        for (SourceRow source : sources) {
            array.put(new JSONObject().put("smallGroupId", source.smallGroupId)
                    .put("name", names.getOrDefault(source.smallGroupId, "Small Group " + source.smallGroupId))
                    .put("level", api(source.level)));
        }
        return array;
    }

    private List<MemberRow> newMembers(RoundRow round, Roster roster, List<MemberRow> previousMembers,
            TopicRow topic, User addedBy, LocalDateTime now) {
        Map<Long, MemberRow> previous = new HashMap<>();
        for (MemberRow member : previousMembers) {
            previous.put(member.userId, member);
        }
        Map<Long, LocalDateTime> optOuts = store.optOuts(topic.id);
        List<MemberRow> members = new ArrayList<>();
        for (Candidate candidate : roster.admitted) {
            long userId = candidate.userIdHint();
            MemberRow carried = previous.get(userId);
            MemberRow member = new MemberRow();
            member.roundId = round.id == null ? 0 : round.id;
            member.userId = userId;
            member.addedByUserId = addedBy.getUserId();
            member.carriedFromMemberId = carried == null ? null : carried.id;
            // Small Group design 6.1: choosing Group or Reviewer was already a yes to reviewing.
            member.needsConfirmation = !roster.preconfirmed.contains(userId)
                    && (ReviewRows.EVERYONE.equals(round.confirmMode) || carried == null
                            || optOuts.containsKey(userId));
            member.createdAt = now;
            member.updatedAt = now;
            members.add(member);
        }
        return members;
    }

    /** Negative signals of rounds design 4.0 for the people on a roster. */
    private JSONArray signals(Loaded loaded, List<RoundRow> rounds, RoundRow previous, List<MemberRow> members) {
        JSONArray signals = new JSONArray();
        if (members.isEmpty()) {
            return signals;
        }
        Map<Long, LocalDateTime> optOuts = store.optOuts(loaded.topic.id);
        Map<Long, List<Integer>> declined = new HashMap<>();
        List<RoundRow> ordered = new ArrayList<>(rounds);
        ordered.sort(Comparator.comparingInt((RoundRow r) -> r.number));
        for (RoundRow round : ordered) {
            if (round.id == null || ReviewRows.CANCELLED.equals(round.state)) {
                continue;
            }
            for (MemberRow member : store.members(round.id)) {
                if (member.declinedRoundAt != null) {
                    declined.computeIfAbsent(member.userId, key -> new ArrayList<>()).add(round.number);
                }
            }
        }
        Map<Long, ReviewStatus.Reviewer> lastStatuses = previous == null || previous.openedAt == null
                ? Map.of()
                : ReviewStatus.compute(data(previous, rounds), store.comments(loaded.document.id));
        Map<Long, Person> people = store.people(members.stream().map(m -> m.userId).filter(id -> id > 0).toList());
        for (MemberRow member : members) {
            if (member.userId <= 0) {
                continue;
            }
            Person person = people.get(member.userId);
            String name = person == null || person.displayName == null ? "" : person.displayName;
            if (optOuts.containsKey(member.userId)) {
                signals.put(new JSONObject().put("userId", member.userId).put("displayName", name)
                        .put("signal", "opted_out_future").put("at", ApiTime.format(optOuts.get(member.userId))));
            }
            if (declined.containsKey(member.userId)) {
                signals.put(new JSONObject().put("userId", member.userId).put("displayName", name)
                        .put("signal", "not_this_round").put("rounds", new JSONArray(declined.get(member.userId))));
            }
            ReviewStatus.Reviewer last = lastStatuses.get(member.userId);
            if (last != null && (ReviewStatus.NOT_STARTED.equals(last.status)
                    || ReviewStatus.INVITED.equals(last.status))) {
                signals.put(new JSONObject().put("userId", member.userId).put("displayName", name)
                        .put("signal", "did_not_start"));
            }
        }
        return signals;
    }

    private List<QuestionRow> copyQuestions(JSONObject body, RoundRow previous, User user, LocalDateTime now) {
        if (!body.has("copyQuestionIds") || body.isNull("copyQuestionIds")) {
            return List.of();
        }
        if (!(body.get("copyQuestionIds") instanceof JSONArray array)) {
            throw GuideApiException.invalidField("copyQuestionIds", "copyQuestionIds must be a list of question ids.");
        }
        if (array.isEmpty()) {
            return List.of();
        }
        if (previous == null) {
            throw GuideApiException.invalidField("copyQuestionIds", "There is no previous round to copy questions from.");
        }
        Map<Long, QuestionRow> available = new HashMap<>();
        for (QuestionRow question : store.questions(previous.id)) {
            if (!ReviewRows.Q_WITHDRAWN.equals(question.state)) {
                available.put(question.id, question);
            }
        }
        List<QuestionRow> copies = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            long id = positiveLong(array.get(i), "copyQuestionIds");
            QuestionRow source = available.get(id);
            if (source == null) {
                throw GuideApiException.invalidField("copyQuestionIds",
                        "Question " + id + " is not a question of the previous round that can be copied.");
            }
            if (!seen.add(id)) {
                continue;
            }
            QuestionRow copy = new QuestionRow();
            copy.anchor = source.anchor;
            copy.blockIndex = source.blockIndex;
            copy.snippet = source.snippet;
            copy.text = source.text;
            copy.type = source.type;
            copy.options = new ArrayList<>(source.options);
            copy.allowOther = source.allowOther;
            copy.required = source.required;
            copy.state = ReviewRows.Q_OPEN;
            copy.copiedFromQuestionId = source.id;
            copy.createdByUserId = user.getUserId();
            copy.createdAt = now.plusNanos(1_000_000L * i);
            copy.updatedByUserId = user.getUserId();
            copy.updatedAt = now;
            copies.add(copy);
        }
        if (copies.size() > MAX_QUESTIONS) {
            throw GuideApiException.invalidField("copyQuestionIds", "A review round can have at most 20 questions.");
        }
        return copies;
    }

    /** Reviewers who are Complete with {@code before} and not with {@code after} (contract 12.5). */
    private List<MemberRow> reopened(Loaded loaded, RoundData before, List<QuestionRow> after) {
        if (!before.round().active()) {
            return List.of();
        }
        List<CommentRow> comments = store.comments(loaded.document.id);
        List<QuestionRow> placed = new ArrayList<>();
        for (QuestionRow question : after) {
            if (question.id == null) {
                question = question.copy();
                question.id = -1L; // not saved yet
            }
            placed.add(question);
        }
        after = placed;
        Map<Long, ReviewStatus.Reviewer> was = ReviewStatus.compute(before, comments);
        Map<Long, ReviewStatus.Reviewer> now = ReviewStatus.compute(new RoundData(before.round(), before.nextOpenedAt(),
                before.members(), after, before.answers()), comments);
        List<MemberRow> reopened = new ArrayList<>();
        for (ReviewStatus.Reviewer reviewer : was.values()) {
            ReviewStatus.Reviewer next = now.get(reviewer.member.userId);
            if (ReviewStatus.COMPLETE.equals(reviewer.status) && next != null
                    && !ReviewStatus.COMPLETE.equals(next.status)) {
                reopened.add(reviewer.member);
            }
        }
        return reopened;
    }

    private void accept(MemberRow member, TopicRow topic, User user, LocalDateTime now, boolean explicit) {
        if (member.confirmedAt == null) {
            member.confirmedAt = now;
        }
        member.declinedRoundAt = null;
        if (explicit) {
            member.respondedAt = now;
        }
        member.updatedAt = now;
        store.saveMembers(List.of(member));
        if (topic != null) {
            store.clearOptOut(user.getUserId(), topic.id);
            follow(topic, user);
        }
    }

    private void follow(TopicRow topic, User user) {
        try {
            store.follow(topic, user);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not make a reviewer a follower of topic " + topic.id, ex);
        }
    }

    // ------------------------------------------------------------------
    // Field parsing
    // ------------------------------------------------------------------

    private String roundLabel(Loaded loaded, JSONObject body) {
        if (!body.has("label") || !(body.get("label") instanceof String raw) || raw.isBlank()) {
            throw GuideApiException.invalidField("label", "A label of the guide is required.");
        }
        String label = raw.trim();
        GuideLabels.Facts facts = store.labelFacts(loaded.document.id);
        boolean published = facts.uploads.containsKey(label) || facts.urlLabels.contains(label);
        if (label.length() > GuideLabels.MAX_LABEL || !facts.isKnown(label) || !published) {
            throw GuideApiException.invalidField("label",
                    "The label must have a hosted upload or a registered URL on this guide.");
        }
        GuideLabels.Policy policy = facts.policy(label);
        if (policy != null && policy.closed()) {
            throw GuideApiException.invalidState("Comments are closed on " + label + ", so it cannot be reviewed.");
        }
        return label;
    }

    private long roundAuthor(Loaded loaded, JSONObject body, long fallback) {
        if (!body.has("roundAuthorUserId") || body.isNull("roundAuthorUserId")) {
            return fallback;
        }
        long id = positiveLong(body.get("roundAuthorUserId"), "roundAuthorUserId");
        User author = store.user(id);
        if (author == null || !store.canEdit(author, loaded.topic)) {
            throw GuideApiException.invalidField("roundAuthorUserId",
                    "The round author must be a champion, Support, or space admin of the topic.");
        }
        return id;
    }

    private static String focus(JSONObject body) {
        if (!body.has("focus") || body.isNull("focus")) {
            return null;
        }
        if (!(body.get("focus") instanceof String raw)) {
            throw GuideApiException.invalidField("focus", "Focus must be text of at most 1,000 characters.");
        }
        String focus = raw.trim();
        if (focus.length() > MAX_FOCUS) {
            throw GuideApiException.invalidField("focus", "Focus must be at most 1,000 characters.");
        }
        return focus.isEmpty() ? null : focus;
    }

    private static String confirmMode(JSONObject body, RoundRow previous, LocalDateTime now) {
        if (body.has("confirmMode") && !body.isNull("confirmMode")) {
            Object raw = body.get("confirmMode");
            String value = raw instanceof String text ? text.trim().toUpperCase(Locale.ROOT) : "";
            if (!ReviewRows.NEW_ONLY.equals(value) && !ReviewRows.EVERYONE.equals(value)) {
                throw GuideApiException.invalidField("confirmMode", "confirmMode must be new_only or everyone.");
            }
            return value;
        }
        if (previous != null && previous.closesAt != null
                && previous.closesAt.isAfter(now.minus(CONFIRM_EVERYONE_AFTER))) {
            return ReviewRows.NEW_ONLY;
        }
        return ReviewRows.EVERYONE;
    }

    private static void checkOrder(LocalDateTime startsAt, LocalDateTime remindAt, LocalDateTime closesAt) {
        if (remindAt.isBefore(startsAt)) {
            throw GuideApiException.invalidField("remindAt", "remindAt must be at or after startsAt.");
        }
        if (closesAt.isBefore(remindAt)) {
            throw GuideApiException.invalidField("closesAt", "closesAt must be at or after remindAt.");
        }
        if (!closesAt.isAfter(startsAt)) {
            throw GuideApiException.invalidField("closesAt", "closesAt must be after startsAt.");
        }
    }

    private static void requirePlanned(RoundRow round, String field) {
        if (!ReviewRows.PLANNED.equals(round.state)) {
            throw GuideApiException.invalidState(field + " can only change while the round is planned.");
        }
    }

    private static LocalDateTime requiredTime(JSONObject body, String field) {
        if (!body.has(field) || !(body.get(field) instanceof String raw)) {
            throw GuideApiException.invalidField(field, field + " must be an ISO-8601 timestamp.");
        }
        try {
            return ApiTime.parse(raw).truncatedTo(ChronoUnit.MILLIS);
        } catch (DateTimeParseException ex) {
            throw GuideApiException.invalidField(field, field + " must be an ISO-8601 timestamp.");
        }
    }

    private static boolean optionalBoolean(JSONObject body, String field) {
        if (!body.has(field) || body.isNull(field)) {
            return false;
        }
        if (!(body.get(field) instanceof Boolean value)) {
            throw GuideApiException.invalidField(field, field + " must be true or false.");
        }
        return value;
    }

    private static long positiveLong(Object raw, String field) {
        if (!(raw instanceof Number number) || number.doubleValue() != number.longValue() || number.longValue() <= 0) {
            throw GuideApiException.invalidField(field, field + " must hold positive whole numbers.");
        }
        return number.longValue();
    }

    private static void placeQuestion(QuestionRow question, JSONObject body, boolean creating) {
        if (!body.has("anchor") || body.isNull("anchor")) {
            if (creating || body.has("blockIndex") || body.has("snippet")) {
                throw GuideApiException.invalidField("anchor", "An anchor is required.");
            }
            return;
        }
        String anchor = anchor(body);
        question.anchor = anchor;
        if (ReviewRows.DOCUMENT_ANCHOR.equals(anchor)) {
            refuseDocumentBlock(body);
            question.blockIndex = null;
            question.snippet = null;
            return;
        }
        if (body.has("blockIndex") && !body.isNull("blockIndex")) {
            question.blockIndex = GuideCommentService.requiredBlockIndex(body);
        } else if (creating || body.has("blockIndex")) {
            question.blockIndex = null;
        }
        if (body.has("snippet") || creating) {
            question.snippet = GuideCommentService.optionalSnippet(body);
        }
    }

    /** An anchor as in contract 1.1, including {@code _document}. */
    static String anchor(JSONObject body) {
        if (body.has("anchor") && body.get("anchor") instanceof String raw
                && ReviewRows.DOCUMENT_ANCHOR.equals(raw.trim())) {
            return ReviewRows.DOCUMENT_ANCHOR;
        }
        return GuideCommentService.requiredAnchor(body);
    }

    /** {@code _document} has no block: blockIndex and snippet must be absent or null. */
    static void refuseDocumentBlock(JSONObject body) {
        for (String field : List.of("blockIndex", "snippet")) {
            if (body.has(field) && !body.isNull(field)) {
                throw GuideApiException.invalidField(field, "A whole-document item has no " + field + ".");
            }
        }
    }

    private static String questionText(JSONObject body) {
        return boundedText(body, "text", MAX_QUESTION_TEXT, true,
                "Question text must be 1 to 300 characters on one line.");
    }

    private static String questionType(JSONObject body) {
        Object raw = body.opt("type");
        String type = raw instanceof String text ? text.trim().toUpperCase(Locale.ROOT) : "";
        if (!List.of(ReviewRows.YES_NO, ReviewRows.CHOOSE_ONE, ReviewRows.CHOOSE_ANY, ReviewRows.SHORT_TEXT,
                ReviewRows.LONG_TEXT).contains(type)) {
            throw GuideApiException.invalidField("type",
                    "Type must be yes_no, choose_one, choose_any, short_text, or long_text.");
        }
        return type;
    }

    private static List<Option> options(JSONObject body, String type) {
        boolean choice = ReviewRows.CHOOSE_ONE.equals(type) || ReviewRows.CHOOSE_ANY.equals(type);
        boolean sent = body.has("options") && !body.isNull("options");
        if (!choice) {
            if (sent) {
                throw GuideApiException.invalidField("options", "Only choose_one and choose_any questions have options.");
            }
            return List.of();
        }
        if (!sent || !(body.get("options") instanceof JSONArray array)) {
            throw GuideApiException.invalidField("options", "A choice question needs 2 to 12 options.");
        }
        if (array.length() < 2 || array.length() > OPTION_KEYS.size()) {
            throw GuideApiException.invalidField("options", "A choice question needs 2 to 12 options.");
        }
        List<Option> options = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            if (!(array.get(i) instanceof String raw) || raw.trim().isEmpty() || raw.trim().length() > MAX_OPTION) {
                throw GuideApiException.invalidField("options", "Each option must be 1 to 200 characters.");
            }
            String text = raw.trim();
            if (!seen.add(text.toLowerCase(Locale.ROOT))) {
                throw GuideApiException.invalidField("options", "Options must be different from each other.");
            }
            options.add(new Option(OPTION_KEYS.get(i), text));
        }
        return options;
    }

    private static boolean allowOther(JSONObject body, String type) {
        boolean allow = optionalBoolean(body, "allowOther");
        boolean choice = ReviewRows.CHOOSE_ONE.equals(type) || ReviewRows.CHOOSE_ANY.equals(type);
        if (allow && !choice) {
            throw GuideApiException.invalidField("allowOther", "Only choose_one and choose_any questions can allow Other.");
        }
        return allow;
    }

    private static boolean requiredFlag(JSONObject body) {
        if (!body.has("required") || !(body.get("required") instanceof Boolean value)) {
            throw GuideApiException.invalidField("required", "required must be true or false.");
        }
        return value;
    }

    private static List<String> optionTexts(List<Option> options) {
        return options.stream().map(Option::text).toList();
    }

    private static AnswerRow parseAnswer(QuestionRow question, JSONObject body) {
        AnswerRow answer = new AnswerRow();
        boolean choices = body.has("choices") && !body.isNull("choices");
        boolean text = body.has("text") && !body.isNull("text");
        boolean other = body.has("otherText") && !body.isNull("otherText");
        if (question.textType()) {
            if (choices) {
                throw GuideApiException.invalidField("choices", "A text question takes text, not choices.");
            }
            if (other) {
                throw GuideApiException.invalidField("otherText", "A text question takes text, not otherText.");
            }
            boolean shortText = ReviewRows.SHORT_TEXT.equals(question.type);
            answer.text = boundedText(body, "text", shortText ? MAX_SHORT : MAX_LONG, shortText,
                    shortText ? "The answer must be 1 to 200 characters on one line."
                            : "The answer must be 1 to 4,000 characters.");
        } else {
            if (text) {
                throw GuideApiException.invalidField("text", "A choice question takes choices, not text.");
            }
            if (!choices || !(body.get("choices") instanceof JSONArray array)) {
                throw GuideApiException.invalidField("choices", "choices must be a list of option keys.");
            }
            Set<String> allowed = new LinkedHashSet<>();
            for (Option option : displayOptions(question)) {
                allowed.add(option.key());
            }
            if (question.allowOther) {
                allowed.add(OTHER);
            }
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                if (!(array.get(i) instanceof String key) || !allowed.contains(key) || keys.contains(key)) {
                    throw GuideApiException.invalidField("choices", "choices must be distinct keys of the question's options.");
                }
                keys.add(key);
            }
            boolean single = ReviewRows.YES_NO.equals(question.type) || ReviewRows.CHOOSE_ONE.equals(question.type);
            if (single && keys.size() != 1) {
                throw GuideApiException.invalidField("choices", "Choose exactly one option.");
            }
            List<String> ordered = new ArrayList<>();
            for (String key : allowed) {
                if (keys.contains(key)) {
                    ordered.add(key);
                }
            }
            answer.choices = ordered;
            if (keys.contains(OTHER)) {
                answer.otherText = boundedText(body, "otherText", MAX_OPTION, true,
                        "otherText must be 1 to 200 characters on one line.");
            } else if (other) {
                throw GuideApiException.invalidField("otherText", "otherText goes only with the other choice.");
            }
        }
        if (body.has("note") && !body.isNull("note")) {
            if (!(body.get("note") instanceof String raw) || raw.trim().length() > MAX_NOTE) {
                throw GuideApiException.invalidField("note", "The note must be at most 500 characters.");
            }
            answer.note = raw.trim().isEmpty() ? null : raw.trim();
        }
        return answer;
    }

    private static String boundedText(JSONObject body, String field, int max, boolean oneLine, String message) {
        if (!body.has(field) || !(body.get(field) instanceof String raw)) {
            throw GuideApiException.invalidField(field, message);
        }
        String text = raw.trim();
        if (text.isEmpty() || text.length() > max || (oneLine && (text.contains("\n") || text.contains("\r")))) {
            throw GuideApiException.invalidField(field, message);
        }
        return text;
    }

    private static void refuseUnknown(JSONObject body, Set<String> allowed) {
        for (String key : body.keySet()) {
            if (!allowed.contains(key)) {
                throw GuideApiException.invalidField(key, "That field is not accepted on this request.");
            }
        }
    }

    private static void checkExpected(JSONObject body, LocalDateTime updatedAt, java.util.function.Supplier<String> current) {
        if (!body.has("expectedUpdatedAt") || body.isNull("expectedUpdatedAt")) {
            return;
        }
        if (!(body.get("expectedUpdatedAt") instanceof String text)) {
            throw GuideApiException.invalidField("expectedUpdatedAt", "expectedUpdatedAt must be an ISO-8601 timestamp.");
        }
        GuideCommentService.parseTime(text, "expectedUpdatedAt");
        if (!ApiTime.sameInstant(updatedAt, text)) {
            throw GuideApiException.conflict("It was changed by someone else. Refresh and try again.", current.get());
        }
    }

    private static void recordChange(JSONObject change, String field, Object from, Object to) {
        if (Objects.equals(from, to)) {
            return;
        }
        JSONObject fromTo = new JSONObject();
        fromTo.put("from", from == null ? JSONObject.NULL : from);
        fromTo.put("to", to == null ? JSONObject.NULL : to);
        change.put(field, fromTo);
    }

    // ------------------------------------------------------------------
    // Loading and access
    // ------------------------------------------------------------------

    private String pageLabel(Loaded loaded, String label, String pageUrl) {
        if (label != null && !label.isBlank()) {
            String name = label.trim();
            if (name.length() > GuideLabels.MAX_LABEL) {
                throw GuideApiException.invalidField("label", "Label must be at most 64 characters.");
            }
            return name;
        }
        if (pageUrl == null || pageUrl.isBlank()) {
            return null;
        }
        if (pageUrl.trim().length() > GuideLabels.MAX_PAGE_URL) {
            throw GuideApiException.invalidField("pageUrl", "pageUrl must be at most 2,000 characters.");
        }
        return GuideLabels.resolve(pageUrl.trim(), loaded.document.documentKey, store.publicBaseUrl(),
                loaded.document.urls);
    }

    /** The label a write belongs to (contract 5.4.1); refuses a Closed label. */
    private String writeLabel(Loaded loaded, JSONObject body) {
        String pageUrl = GuideCommentService.optionalPageUrl(body);
        if (pageUrl == null) {
            return null;
        }
        String label = GuideLabels.resolve(pageUrl, loaded.document.documentKey, store.publicBaseUrl(),
                loaded.document.urls);
        if (label == null) {
            return null;
        }
        GuideLabels.Policy policy = store.labelFacts(loaded.document.id).policy(label);
        if (policy != null && policy.closed()) {
            throw GuideApiException.commentsClosed();
        }
        return label;
    }

    private record AnswerTarget(Loaded loaded, RoundRow round, MemberRow member, QuestionRow question) {
    }

    private AnswerTarget answerTarget(User user, String documentKey, long roundId, long questionId) {
        Loaded loaded = requireComment(user, documentKey);
        RoundRow round = roundOf(loaded, roundId);
        QuestionRow question = null;
        for (QuestionRow candidate : store.questions(round.id)) {
            if (candidate.id == questionId) {
                question = candidate;
            }
        }
        if (question == null) {
            throw GuideApiException.notFound("That question was not found.");
        }
        MemberRow member = memberOf(round, user);
        if (member == null) {
            throw GuideApiException.forbidden("Only the round's reviewers can answer its questions.");
        }
        if (!round.active() || !question.open()) {
            throw GuideApiException.invalidState("This question is not taking answers.");
        }
        GuideLabels.Policy policy = store.labelFacts(loaded.document.id).policy(round.label);
        if (policy != null && policy.closed()) {
            throw GuideApiException.commentsClosed();
        }
        return new AnswerTarget(loaded, round, member, question);
    }

    private RoundData data(RoundRow round, List<RoundRow> guideRounds) {
        if (round.id == null) {
            return new RoundData(round, null, List.of(), List.of(), List.of());
        }
        return new RoundData(round, ReviewStatus.nextOpenedAt(round, guideRounds), store.members(round.id),
                store.questions(round.id), store.answers(round.id));
    }

    private CommentRow liveSummary(long documentId, long roundId, long userId) {
        CommentRow found = null;
        for (CommentRow row : store.comments(documentId)) {
            if (row.reviewRoundId != null && row.reviewRoundId == roundId && row.userId == userId && !row.deleted()
                    && !row.withdrawn() && (found == null || row.createdAt.isAfter(found.createdAt))) {
                found = row;
            }
        }
        return found;
    }

    private MemberRow memberOf(RoundRow round, User user) {
        if (user == null || user.getUserId() == null || round.id == null) {
            return null;
        }
        for (MemberRow member : store.members(round.id)) {
            if (member.userId == user.getUserId()) {
                return member;
            }
        }
        return null;
    }

    private RoundRow roundOf(Loaded loaded, long roundId) {
        RoundRow round = store.round(roundId);
        if (round == null || round.documentId != loaded.document.id) {
            throw GuideApiException.notFound("That review round was not found.");
        }
        return round;
    }

    private static Set<Long> peopleIds(RoundData data) {
        Set<Long> ids = new LinkedHashSet<>();
        for (MemberRow member : data.members()) {
            ids.add(member.userId);
        }
        for (QuestionRow question : data.questions()) {
            ids.add(question.createdByUserId);
            if (question.resolvedByUserId != null) {
                ids.add(question.resolvedByUserId);
            }
        }
        return ids;
    }

    private Loaded requireAuthor(User user, String documentKey) {
        Loaded loaded = load(user, documentKey);
        if (!loaded.canView || !loaded.canEdit) {
            throw GuideApiException.notEditor(loaded.canView && loaded.topic != null ? loaded.topic.name : null);
        }
        return loaded;
    }

    private Loaded requireComment(User user, String documentKey) {
        Loaded loaded = requireView(user, documentKey);
        if (!loaded.document.active) {
            throw GuideApiException.documentInactive();
        }
        return loaded;
    }

    private Loaded requireView(User user, String documentKey) {
        Loaded loaded = load(user, documentKey);
        if (!loaded.canView) {
            throw GuideApiException.forbidden("You cannot view this guide.");
        }
        return loaded;
    }

    private Loaded load(User user, String documentKey) {
        String key;
        try {
            key = GuideUrlRules.documentKey(documentKey);
        } catch (GuideApiException ex) {
            throw GuideApiException.notFound("That guide was not found.");
        }
        DocumentRow document = store.documentByKey(key);
        if (document == null || document.id == null) {
            throw GuideApiException.notFound("That guide was not found.");
        }
        TopicRow topic = store.topic(document.topicId);
        boolean canView = topic != null && canRead(user, topic, document);
        boolean canEdit = canView && store.canEdit(user, topic);
        return new Loaded(document, topic, canView, canEdit);
    }

    /** Topic view access, narrowed by the guide's audience (Small Group design, Section 3.3). */
    private boolean canRead(User user, TopicRow topic, DocumentRow document) {
        return GuideAudience.canRead(document, store.canView(user, topic),
                GuideAudience.groupOnly(document) && store.canEdit(user, topic),
                () -> store.inAudience(user, document));
    }

    private Change change(Loaded loaded, String kind, JSONObject detail, RoundRow round, User user, Long tokenId) {
        JSONObject json = new JSONObject();
        json.put(kind, detail);
        return new Change(json, loaded.topic.id, user.getUserId(), tokenId, "API");
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MILLIS);
    }

    private static String displayName(User user) {
        String name = user.getFullName();
        return name == null || name.isBlank() ? user.getEmail() : name;
    }

    private static Object time(LocalDateTime value) {
        String formatted = ApiTime.format(value);
        return formatted == null ? JSONObject.NULL : formatted;
    }

    private static String api(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    private static AuditRow audit(Long commentId, User user, Long tokenId, LocalDateTime at, String field,
            String oldValue, String newValue) {
        AuditRow audit = new AuditRow();
        audit.commentId = commentId;
        audit.userId = user.getUserId();
        audit.tokenId = tokenId;
        audit.at = at;
        audit.field = field;
        audit.oldValue = oldValue;
        audit.newValue = newValue;
        return audit;
    }

    private static void safely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "A review round notice failed", ex);
        }
    }

    private static final Comparator<QuestionRow> QUESTION_ORDER =
            Comparator.comparing((QuestionRow q) -> q.createdAt).thenComparing(q -> q.id);

    public record SummaryResult(long commentId, boolean created, JSONObject thread) {
    }

    public record RoundResult(int status, JSONObject body) {
    }

    /** An {@code es_topic_change} row (contract 11.7, 12.5): {@code change_type} GUIDE. */
    public record Change(JSONObject json, long topicId, long userId, Long tokenId, String source) {
    }

    private record Loaded(DocumentRow document, TopicRow topic, boolean canView, boolean canEdit) {
    }

    /** Renders a comment thread as contract 5.2 does, for the 11.3 response. */
    interface ThreadRenderer {
        JSONObject thread(User user, long commentId);
    }

    /** Created on first use, so the two services do not build each other forever. */
    private static final class LazyThreads implements ThreadRenderer {
        private GuideCommentService comments;

        @Override
        public synchronized JSONObject thread(User user, long commentId) {
            if (comments == null) {
                comments = new GuideCommentService();
            }
            return comments.comment(user, commentId);
        }
    }

    interface Store {
        DocumentRow documentByKey(String key);

        DocumentRow documentById(long id);

        TopicRow topic(long topicId);

        boolean canView(User user, TopicRow topic);

        boolean canEdit(User user, TopicRow topic);

        /** A reader of a group-only guide through its Small Group ({@link GuideAudience#inSmallGroup}). */
        default boolean inAudience(User user, DocumentRow document) {
            return false;
        }

        /** Space admin of the topic's space, or a global admin. */
        boolean canAdministerSpace(User user, TopicRow topic);

        User user(long userId);

        /** The non-deleted account with this email, or null. */
        User accountByEmail(String email);

        /** The pending-account rule of the person picker; null when the address cannot be used. */
        User createAccount(String email);

        void grantSpaceAccess(TopicRow topic, User person, User actor);

        /** Makes the person a follower of the topic unless they already follow it. */
        void follow(TopicRow topic, User person);

        /** People by id; a pending account shows its email as its display name (contract 11.5). */
        Map<Long, Person> people(Collection<Long> userIds);

        GuideLabels.Facts labelFacts(long documentId);

        String publicBaseUrl();

        List<CommentRow> comments(long documentId);

        void insertComment(CommentRow row, List<AuditRow> audits);

        void updateComment(CommentRow row, List<AuditRow> audits);

        List<RoundRow> rounds(long documentId);

        RoundRow round(long roundId);

        List<RoundRow> roundsInStates(Collection<String> states);

        List<Long> activeRoundIdsForMember(long userId);

        List<Long> activeRoundIdsForAuthor(long userId);

        /** Every round the user is on the roster of, whatever its state. */
        default List<Long> roundIdsForMember(long userId) {
            return List.of();
        }

        /** The topic's champions' user ids, for the round author choice. */
        default List<Long> championIds(long topicId) {
            return List.of();
        }

        List<MemberRow> members(long roundId);

        List<QuestionRow> questions(long roundId);

        List<AnswerRow> answers(long roundId);

        /** "Remove me from future review rounds" for the topic: user id to when. */
        Map<Long, LocalDateTime> optOuts(long topicId);

        void setOptOut(long userId, long topicId, LocalDateTime at);

        void clearOptOut(long userId, long topicId);

        /**
         * One transaction: the round (inserted when its id is null), other rounds'
         * changes, member inserts and updates, member deletes, new questions, and an
         * {@code es_topic_change} row when {@code change} is not null. Sets new ids.
         */
        void saveRound(RoundRow round, List<RoundRow> others, List<MemberRow> members, List<Long> removedMemberIds,
                List<QuestionRow> questions, Change change);

        void saveMembers(List<MemberRow> members);

        /**
         * The Small Groups the caller can draw reviewers from (Small Group design 6.2):
         * those of initiatives they can see, and those on this topic or linked to this
         * guide. Cancelled groups are left out. Each comes with its active participants.
         */
        default List<SmallGroupRow> smallGroupChoices(User caller, TopicRow topic, long documentId) {
            return List.of();
        }

        /** The Small Group audiences a round was given, oldest first. */
        default List<SourceRow> sources(long roundId) {
            return List.of();
        }

        /** Small Group names by id. */
        default Map<Long, String> smallGroupNames(Collection<Long> smallGroupIds) {
            return Map.of();
        }

        /** Inserts the round's new Small Group audiences. */
        default void saveSources(List<SourceRow> sources) {
        }

        /** Every round audience drawn from the Small Group, whatever the round's state. */
        default List<SourceRow> sourcesForGroup(long smallGroupId) {
            return List.of();
        }

        /** One Small Group with its active participants, or null; no access check. */
        default SmallGroupRow smallGroup(long smallGroupId) {
            return null;
        }

        /** Inserts or updates the question, with an {@code es_topic_change} row when {@code change} is not null. */
        void saveQuestion(QuestionRow question, Change change);

        /** Inserts or updates the answer and the question's lock and update time, in one transaction. */
        void saveAnswer(AnswerRow answer, QuestionRow question);

        void deleteAnswer(AnswerRow answer, QuestionRow question);
    }
}
