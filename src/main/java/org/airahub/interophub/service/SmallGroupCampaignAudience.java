package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.airahub.interophub.model.EsInitiativeMember;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Who a Small Group invitation campaign reaches (Small Group design, Section 8.1):
 * followers of chosen topics, roster people in chosen statuses, and individual
 * email addresses. People are merged by email; the first source that names someone
 * keeps them. Those who already answered, who opted out of all email, who unfollowed,
 * who were already invited, or who run the initiative are left out and counted.
 * No database here: the facts come in through {@link Facts}.
 */
public final class SmallGroupCampaignAudience {

    /** The audience as staff chose it, stored as the campaign's audience_json. */
    public record Choice(List<Long> topicIds, Set<EsInitiativeMember.MemberStatus> statuses, List<String> emails) {

        public Choice {
            topicIds = topicIds == null ? List.of() : List.copyOf(new LinkedHashSet<>(topicIds));
            statuses = statuses == null || statuses.isEmpty() ? Set.of()
                    : Set.copyOf(statuses);
            emails = emails == null ? List.of() : List.copyOf(emails);
        }

        public boolean isEmpty() {
            return topicIds.isEmpty() && statuses.isEmpty() && emails.isEmpty();
        }

        public String toJson() {
            JSONObject json = new JSONObject();
            json.put("topicIds", new JSONArray(topicIds));
            List<String> statusNames = new ArrayList<>();
            for (EsInitiativeMember.MemberStatus status : EsInitiativeMember.MemberStatus.values()) {
                if (statuses.contains(status)) {
                    statusNames.add(status.name());
                }
            }
            json.put("rosterStatuses", new JSONArray(statusNames));
            json.put("emails", new JSONArray(emails));
            return json.toString();
        }

        public static Choice fromJson(String text) {
            if (text == null || text.isBlank()) {
                return new Choice(List.of(), Set.of(), List.of());
            }
            JSONObject json = new JSONObject(text);
            List<Long> topics = new ArrayList<>();
            JSONArray topicArray = json.optJSONArray("topicIds");
            for (int i = 0; topicArray != null && i < topicArray.length(); i++) {
                topics.add(topicArray.getLong(i));
            }
            Set<EsInitiativeMember.MemberStatus> statuses = new LinkedHashSet<>();
            JSONArray statusArray = json.optJSONArray("rosterStatuses");
            for (int i = 0; statusArray != null && i < statusArray.length(); i++) {
                try {
                    statuses.add(EsInitiativeMember.MemberStatus.valueOf(statusArray.getString(i)));
                } catch (IllegalArgumentException ignored) {
                    // A status that no longer exists is dropped.
                }
            }
            List<String> emails = new ArrayList<>();
            JSONArray emailArray = json.optJSONArray("emails");
            for (int i = 0; emailArray != null && i < emailArray.length(); i++) {
                emails.add(emailArray.getString(i));
            }
            return new Choice(topics, statuses, emails);
        }

        /** This choice without the typed entries that aren't email addresses, as it is stored. */
        public Choice withoutBadEmails() {
            List<String> kept = new ArrayList<>();
            for (String email : emails) {
                String normalized = EsNormalizer.normalizeEmail(email);
                if (normalized != null && PersonNames.looksLikeEmail(normalized)) {
                    kept.add(email.trim());
                }
            }
            return new Choice(topicIds, statuses, kept);
        }

        /** This choice with more individual emails added (adding people to a campaign later). */
        public Choice withEmails(List<String> more) {
            List<String> merged = new ArrayList<>(emails);
            Set<String> seen = new LinkedHashSet<>();
            for (String email : emails) {
                seen.add(EsNormalizer.normalizeEmail(email));
            }
            for (String email : more) {
                if (seen.add(EsNormalizer.normalizeEmail(email))) {
                    merged.add(email);
                }
            }
            return new Choice(topicIds, statuses, merged);
        }
    }

    /** Where a person came from. */
    public enum Source {
        TOPIC("Topic followers"),
        ROSTER("Initiative roster"),
        INDIVIDUAL("Added by email");

        private final String label;

        Source(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** One person the audience names, before the exclusions. */
    public record Candidate(Source source, String email, Long userId, Long memberId, String firstName,
            String lastName, boolean unfollowed) {

        public String emailNormalized() {
            return EsNormalizer.normalizeEmail(email);
        }

        public String name() {
            String joined = PersonNames.join(firstName, lastName);
            return joined == null || joined.isBlank() ? email : joined;
        }
    }

    /** Why someone is left out, in the order the reasons are checked. */
    public enum Skip {
        NO_EMAIL("has no email address", "have no email address"),
        NOT_AN_EMAIL("not an email address", "not an email address"),
        RUNS_IT("runs this initiative", "run this initiative"),
        ANSWERED("already answered", "already answered"),
        OPTED_OUT("opted out of email", "opted out of email"),
        UNFOLLOWED("unfollowed", "unfollowed"),
        INVITED("already invited", "already invited");

        private final String one;
        private final String many;

        Skip(String one, String many) {
            this.one = one;
            this.many = many;
        }

        String phrase(int count) {
            return count + " " + (count == 1 ? one : many);
        }
    }

    /** What the database knows about a person; normalized emails throughout. */
    public interface Facts {
        boolean runsInitiative(Long userId, String emailNormalized);

        /** They answered for this group, or are already an active participant. */
        boolean answered(Long userId, String emailNormalized);

        boolean optedOutOfAllEmail(String emailNormalized);

        /** They unfollowed the group topic or the initiative's primary topic. */
        boolean unfollowedGroup(Long userId, String emailNormalized);

        /** An invitation email for this group has already gone to them. */
        boolean alreadyInvited(Long userId, String emailNormalized);
    }

    /** The people to invite, the people left out by reason, and counts by source. */
    public record Result(List<Candidate> recipients, Map<Skip, Integer> skipped, Map<Source, Integer> bySource) {

        public int skippedTotal() {
            int total = 0;
            for (int count : skipped.values()) {
                total += count;
            }
            return total;
        }

        /** "12 already answered, 3 opted out of email", or null when no one is left out. */
        public String skippedSentence() {
            List<String> parts = new ArrayList<>();
            for (Map.Entry<Skip, Integer> entry : skipped.entrySet()) {
                if (entry.getValue() > 0) {
                    parts.add(entry.getKey().phrase(entry.getValue()));
                }
            }
            return parts.isEmpty() ? null : String.join(", ", parts);
        }
    }

    private SmallGroupCampaignAudience() {
    }

    /** Merges the candidates by email, in order, and applies the exclusions. */
    public static Result resolve(List<Candidate> candidates, Facts facts) {
        Map<String, Candidate> people = new LinkedHashMap<>();
        Map<Skip, Integer> skipped = new EnumMap<>(Skip.class);
        Set<String> badEmails = new LinkedHashSet<>();
        for (Candidate candidate : candidates) {
            String key = candidate.emailNormalized();
            if (key == null) {
                skipped.merge(Skip.NO_EMAIL, 1, Integer::sum);
                continue;
            }
            if (!PersonNames.looksLikeEmail(key)) {
                String raw = candidate.email() == null ? "" : candidate.email().trim().toLowerCase(Locale.ROOT);
                if (badEmails.add(raw)) {
                    skipped.merge(Skip.NOT_AN_EMAIL, 1, Integer::sum);
                }
                continue;
            }
            Candidate existing = people.get(key);
            if (existing == null) {
                people.put(key, candidate);
            } else if (existing.unfollowed() && !candidate.unfollowed()) {
                // An active follow of another chosen topic outweighs an unfollowed one.
                people.put(key, candidate);
            }
        }
        List<Candidate> recipients = new ArrayList<>();
        Map<Source, Integer> bySource = new EnumMap<>(Source.class);
        for (Candidate candidate : people.values()) {
            Skip skip = skip(candidate, facts);
            if (skip != null) {
                skipped.merge(skip, 1, Integer::sum);
                continue;
            }
            recipients.add(candidate);
            bySource.merge(candidate.source(), 1, Integer::sum);
        }
        return new Result(recipients, skipped, bySource);
    }

    static Skip skip(Candidate candidate, Facts facts) {
        String email = candidate.emailNormalized();
        Long userId = candidate.userId();
        if (facts.runsInitiative(userId, email)) {
            return Skip.RUNS_IT;
        }
        if (facts.answered(userId, email)) {
            return Skip.ANSWERED;
        }
        if (facts.optedOutOfAllEmail(email)) {
            return Skip.OPTED_OUT;
        }
        if (candidate.unfollowed() || facts.unfollowedGroup(userId, email)) {
            return Skip.UNFOLLOWED;
        }
        if (facts.alreadyInvited(userId, email)) {
            return Skip.INVITED;
        }
        return null;
    }

    /** Email addresses typed one per line, or separated by commas, semicolons or spaces. */
    public static List<String> parseEmails(String text) {
        List<String> emails = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return emails;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String piece : text.split("[\\s,;]+")) {
            String value = piece.trim();
            if (value.startsWith("<") && value.endsWith(">")) {
                value = value.substring(1, value.length() - 1);
            }
            if (!value.isEmpty() && seen.add(value.toLowerCase(Locale.ROOT))) {
                emails.add(value);
            }
        }
        return emails;
    }
}
