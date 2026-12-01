package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure rules and value types for the universal person picker
 * (docs/tasks/universal-person-picker.md, Section 6). No database access, so
 * every rule here is unit tested directly.
 */
public final class PersonPicker {

    /** Most people one picker submit may carry. */
    public static final int MAX_PEOPLE = 50;

    /** Whether a person may be added to a target that sits in a private topic space. */
    public enum SpaceAccess {
        /** The target is not in a private space, or the person is already an active member. */
        MEMBER,
        /** Not a member; this actor may grant whole-space access after confirming. */
        CONFIRM,
        /** Not a member; this actor may not grant access. */
        BLOCKED
    }

    /** One person chosen in the picker, as submitted by the form. */
    public record Person(Long userId, String email, String firstName, String lastName, String organization,
            boolean spaceConfirmed) {

        public String label() {
            String name = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
            if (!name.isEmpty()) {
                return name;
            }
            return email != null ? email : userId != null ? "user " + userId : "someone";
        }
    }

    /** What happened to one submitted person. */
    public enum AddStatus {
        READY,
        ALREADY_IN,
        NEEDS_CONFIRM,
        BLOCKED,
        INVALID
    }

    /** One submitted person's result, for the page message. */
    public record Outcome(String label, AddStatus status, String note) {
    }

    private PersonPicker() {
    }

    /**
     * The page message after a picker submit, e.g. "Added 2 people. Already
     * follows this topic: Ann Lee. Not added: Bob Ray (not in this private
     * topic space)." Returns null when nothing was submitted.
     */
    public static String summarize(List<Outcome> outcomes, String rosterLabel) {
        if (outcomes == null || outcomes.isEmpty()) {
            return null;
        }
        int added = 0;
        List<String> already = new ArrayList<>();
        List<String> notAdded = new ArrayList<>();
        for (Outcome outcome : outcomes) {
            switch (outcome.status()) {
                case READY -> added++;
                case ALREADY_IN -> already.add(outcome.label());
                default -> notAdded.add(outcome.label()
                        + (outcome.note() == null || outcome.note().isBlank() ? "" : " (" + outcome.note() + ")"));
            }
        }
        StringBuilder message = new StringBuilder();
        if (added > 0) {
            message.append("Added ").append(added).append(added == 1 ? " person." : " people.");
        }
        if (!already.isEmpty()) {
            appendSentence(message, (rosterLabel == null ? "Already there" : "Already " + lowerFirst(rosterLabel))
                    + ": " + String.join(", ", already) + ".");
        }
        if (!notAdded.isEmpty()) {
            appendSentence(message, "Not added: " + String.join("; ", notAdded) + ".");
        }
        return message.toString();
    }

    private static void appendSentence(StringBuilder message, String sentence) {
        if (message.length() > 0) {
            message.append(' ');
        }
        message.append(sentence);
    }

    private static String lowerFirst(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        // "Follows this topic" -> "follows this topic"; "Member of this space" -> "member of this space"
        return Character.toLowerCase(value.charAt(0)) + value.substring(1);
    }

    /**
     * Who can see whom. Decided 2026-11-25: champions, staff (support) and
     * admins see every InteropHub user's name, email and organization.
     * Every picker context only admits those roles, so a context that lets
     * the actor in may show full contact details. Tighten here if that changes.
     */
    public static boolean mayShowContactDetails(boolean actorMayUseContext) {
        return actorMayUseContext;
    }

    /**
     * The private-space rule. Non-members of a private space are blocked
     * unless the actor administers the space (or is an app admin), in which
     * case they must confirm whole-space access.
     */
    public static SpaceAccess spaceAccess(boolean targetInPrivateSpace, boolean personIsActiveMember,
            boolean actorMayGrantSpaceAccess) {
        if (!targetInPrivateSpace || personIsActiveMember) {
            return SpaceAccess.MEMBER;
        }
        return actorMayGrantSpaceAccess ? SpaceAccess.CONFIRM : SpaceAccess.BLOCKED;
    }

    /** The confirmation wording shown before whole-space access is granted. */
    public static String spaceConfirmText(String personName, String spaceName) {
        return "This gives " + (personName == null || personName.isBlank() ? "this person" : personName.trim())
                + " access to the entire " + (spaceName == null || spaceName.isBlank() ? "private" : spaceName.trim())
                + " topic space, not just this topic.";
    }

    /** Lower-cased words of a query; a search matches when every word appears in some field. */
    public static List<String> queryWords(String query) {
        List<String> words = new ArrayList<>();
        if (query == null) {
            return words;
        }
        for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }

    /** The word to send to the database: the longest, so the SQL "like" narrows the most. */
    public static String databaseWord(List<String> words) {
        String best = null;
        for (String word : words) {
            if (best == null || word.length() > best.length()) {
                best = word;
            }
        }
        return best;
    }

    public static boolean matchesAll(List<String> words, String... values) {
        if (words.isEmpty()) {
            return false;
        }
        StringBuilder haystack = new StringBuilder();
        for (String value : values) {
            if (value != null) {
                haystack.append(value.toLowerCase(Locale.ROOT)).append(' ');
            }
        }
        String text = haystack.toString();
        for (String word : words) {
            if (!text.contains(word)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reads the people a picker submitted. Each chosen person is a group of
     * fields {@code person.N.userId}, {@code .email}, {@code .firstName},
     * {@code .lastName}, {@code .organization}, {@code .spaceConfirm}. A group
     * with neither a user id nor an email is ignored. Duplicates (same user
     * id or same email) keep the first.
     */
    public static List<Person> parse(Map<String, String[]> parameters) {
        Map<Integer, Map<String, String>> groups = new TreeMap<>();
        if (parameters != null) {
            for (Map.Entry<String, String[]> entry : parameters.entrySet()) {
                String name = entry.getKey();
                if (name == null || !name.startsWith("person.")) {
                    continue;
                }
                int dot = name.indexOf('.', "person.".length());
                if (dot < 0) {
                    continue;
                }
                Integer index = parseIndex(name.substring("person.".length(), dot));
                if (index == null) {
                    continue;
                }
                String[] values = entry.getValue();
                String value = values == null || values.length == 0 ? null : trimToNull(values[0]);
                groups.computeIfAbsent(index, key -> new TreeMap<>()).put(name.substring(dot + 1), value);
            }
        }
        List<Person> people = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (Map<String, String> group : groups.values()) {
            Long userId = parseLong(group.get("userId"));
            String email = group.get("email");
            String emailKey = EsNormalizer.normalizeEmail(email);
            if (userId == null && emailKey == null) {
                continue;
            }
            String key = userId != null ? "u:" + userId : "e:" + emailKey;
            if (seen.contains(key) || (emailKey != null && seen.contains("e:" + emailKey))) {
                continue;
            }
            seen.add(key);
            if (emailKey != null) {
                seen.add("e:" + emailKey);
            }
            people.add(new Person(userId, email, PersonNames.nameOrNull(group.get("firstName")),
                    PersonNames.nameOrNull(group.get("lastName")), limit(group.get("organization"), 200),
                    "1".equals(group.get("spaceConfirm"))));
            if (people.size() >= MAX_PEOPLE) {
                break;
            }
        }
        return people;
    }

    private static Integer parseIndex(String raw) {
        try {
            int value = Integer.parseInt(raw);
            return value >= 0 && value < 1000 ? value : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Long parseLong(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String limit(String value, int max) {
        String trimmed = trimToNull(value);
        return trimmed == null || trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
