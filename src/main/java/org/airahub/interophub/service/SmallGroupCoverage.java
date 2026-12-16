package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.airahub.interophub.model.EsSmallGroupParticipant;

/**
 * Small Group design, Section 8.2: Coverage. Has everyone been reached, and what
 * do they want? One row per person (every invitation, plus active participants
 * added without one), and one per organization on the initiative roster, showing
 * whether any of its contacts has been reached or has answered. Pure: no
 * database. Next steps shows the person's kickoff review round status (Small Group
 * design 6.4); Meetings shows a Group member's answers to step 2 (Section 5.3).
 */
public final class SmallGroupCoverage {

    /** How far we got in reaching someone; the furthest step wins. */
    public enum Reached {
        NOT_YET("Not yet"),
        EMAILED("Emailed"),
        REMINDED("Reminded"),
        BOUNCED("Email bounced"),
        SAW("Saw the page or banner"),
        ADDED("Added by staff");

        private final String label;

        Reached(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Whether this counts as having reached the person. */
        public boolean reached() {
            return this == EMAILED || this == REMINDED || this == SAW || this == ADDED;
        }
    }

    /** The person's answer for this group. */
    public enum Answer {
        NONE("No answer yet"),
        GROUP("Group"),
        REVIEWER("Reviewer"),
        FOLLOWING("Following"),
        DECLINED("Declined"),
        STOPPED_FOLLOWING("Stopped following"),
        OPTED_OUT("Opted out of email");

        private final String label;

        Answer(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** "No answer yet" and "Following" are the follow-up list. */
        public boolean followUp() {
            return this == NONE || this == FOLLOWING;
        }

        static Answer of(EsSmallGroupInvitation.Answer answer) {
            return answer == null ? NONE : valueOf(answer.name());
        }
    }

    /** A Group member's answers about the meetings (Section 8.2). */
    public enum Meetings {
        NOT_ANSWERED("Not answered"),
        ALL("Can attend all"),
        MISS_ONE("Can't attend 1"),
        MISS_MANY("Can't attend 2 or more");

        private final String label;

        Meetings(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Null when there are no meetings to answer for. */
        public static Meetings of(SmallGroupMeetingRules.Summary summary) {
            if (summary == null || summary.counted() == 0) {
                return null;
            }
            if (summary.cantAttend() >= SmallGroupMeetingRules.MANY_MISSED) {
                return MISS_MANY;
            }
            if (summary.cantAttend() == 1) {
                return MISS_ONE;
            }
            return summary.toAnswer() > 0 ? NOT_ANSWERED : ALL;
        }
    }

    /** Whether an organization on the roster has a contact for this group. */
    public enum OrgState {
        NEEDS_CONTACT("Needs a contact"),
        NO_ANSWER("Contacted, no answer"),
        ANSWERED("Answered");

        private final String label;

        OrgState(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** A roster organization, as the page shows it. */
    public record Org(Long id, String name, String rosterStatus) {
    }

    /** One person. {@code orgId}: their roster organization (es_initiative_organization id), or null. */
    public record Person(String name, String email, Long orgId, String organization, String rosterStatus,
            Reached reached, LocalDateTime reachedAt, Answer answer, LocalDateTime answeredAt, String source,
            String kickoff, Meetings meetings, String meetingsDetail, String invites) {

        public Person(String name, String email, Long orgId, String organization, String rosterStatus,
                Reached reached, LocalDateTime reachedAt, Answer answer, LocalDateTime answeredAt, String source,
                String kickoff, Meetings meetings, String meetingsDetail) {
            this(name, email, orgId, organization, rosterStatus, reached, reachedAt, answer, answeredAt, source, kickoff,
                    meetings, meetingsDetail, null);
        }

        public Person(String name, String email, Long orgId, String organization, String rosterStatus,
                Reached reached, LocalDateTime reachedAt, Answer answer, LocalDateTime answeredAt, String source,
                String kickoff) {
            this(name, email, orgId, organization, rosterStatus, reached, reachedAt, answer, answeredAt, source, kickoff,
                    null, null);
        }

        public Person(String name, String email, Long orgId, String organization, String rosterStatus,
                Reached reached, LocalDateTime reachedAt, Answer answer, LocalDateTime answeredAt, String source) {
            this(name, email, orgId, organization, rosterStatus, reached, reachedAt, answer, answeredAt, source, null);
        }
    }

    /** One roster organization: its contacts on the roster, how many were reached, and how many answered. */
    public record Organization(Org org, int contacts, int reached, int answered, String answers, OrgState state) {
    }

    public record Report(List<Person> people, List<Organization> organizations) {

        public Map<Reached, Integer> reachedCounts() {
            Map<Reached, Integer> counts = new EnumMap<>(Reached.class);
            for (Person person : people) {
                counts.merge(person.reached(), 1, Integer::sum);
            }
            return counts;
        }

        public Map<Answer, Integer> answerCounts() {
            Map<Answer, Integer> counts = new EnumMap<>(Answer.class);
            for (Person person : people) {
                counts.merge(person.answer(), 1, Integer::sum);
            }
            return counts;
        }

        public int followUps() {
            int n = 0;
            for (Person person : people) {
                if (person.answer().followUp()) {
                    n++;
                }
            }
            return n;
        }

        public Map<Meetings, Integer> meetingCounts() {
            Map<Meetings, Integer> counts = new EnumMap<>(Meetings.class);
            for (Person person : people) {
                if (person.meetings() != null) {
                    counts.merge(person.meetings(), 1, Integer::sum);
                }
            }
            return counts;
        }

        public Map<OrgState, Integer> orgCounts() {
            Map<OrgState, Integer> counts = new EnumMap<>(OrgState.class);
            for (Organization organization : organizations) {
                counts.merge(organization.state(), 1, Integer::sum);
            }
            return counts;
        }
    }

    /** A participant with their roster row (the row may be null). */
    public record ParticipantRow(EsSmallGroupParticipant participant, EsInitiativeMember member) {
    }

    private SmallGroupCoverage() {
    }

    /** How far we got with one invitation, and when. */
    static Reached reached(EsSmallGroupInvitation invitation) {
        if (invitation.getFirstSeenAt() != null || invitation.getAnsweredAt() != null) {
            return Reached.SAW;
        }
        if (invitation.getBouncedAt() != null) {
            return Reached.BOUNCED;
        }
        if (invitation.getRemindedAt() != null) {
            return Reached.REMINDED;
        }
        return invitation.getInvitedAt() != null ? Reached.EMAILED : Reached.NOT_YET;
    }

    static LocalDateTime reachedAt(EsSmallGroupInvitation invitation, Reached reached) {
        return switch (reached) {
            case SAW -> invitation.getFirstSeenAt() != null ? invitation.getFirstSeenAt() : invitation.getAnsweredAt();
            case BOUNCED -> invitation.getBouncedAt();
            case REMINDED -> invitation.getRemindedAt();
            case EMAILED -> invitation.getInvitedAt();
            default -> null;
        };
    }

    /**
     * Builds the report. {@code names}: a person's name by user id;
     * {@code members}: the initiative roster; {@code orgs}: the roster's
     * organizations.
     */
    public static Report build(List<EsSmallGroupInvitation> invitations, List<ParticipantRow> participants,
            List<EsInitiativeMember> members, List<Org> orgs, Map<Long, String> names) {
        return build(invitations, participants, members, orgs, names, Map.of());
    }

    /** {@code kickoff}: each reviewer's status label in the group's kickoff review round, by user id. */
    public static Report build(List<EsSmallGroupInvitation> invitations, List<ParticipantRow> participants,
            List<EsInitiativeMember> members, List<Org> orgs, Map<Long, String> names, Map<Long, String> kickoff) {
        return build(invitations, participants, members, orgs, names, kickoff, Map.of());
    }

    /** {@code meetings}: each person's step 2 totals, by user id; shown for Group members only. */
    public static Report build(List<EsSmallGroupInvitation> invitations, List<ParticipantRow> participants,
            List<EsInitiativeMember> members, List<Org> orgs, Map<Long, String> names, Map<Long, String> kickoff,
            Map<Long, SmallGroupMeetingRules.Summary> meetings) {
        return build(invitations, participants, members, orgs, names, kickoff, meetings, Map.of());
    }

    /** {@code invites}: each person's meeting invites label, by user id; shown for Group members only. */
    public static Report build(List<EsSmallGroupInvitation> invitations, List<ParticipantRow> participants,
            List<EsInitiativeMember> members, List<Org> orgs, Map<Long, String> names, Map<Long, String> kickoff,
            Map<Long, SmallGroupMeetingRules.Summary> meetings, Map<Long, String> invites) {
        Map<Long, EsInitiativeMember> membersById = new HashMap<>();
        Map<String, EsInitiativeMember> membersByEmail = new HashMap<>();
        Map<Long, EsInitiativeMember> membersByUser = new HashMap<>();
        for (EsInitiativeMember member : members) {
            membersById.put(member.getEsInitiativeMemberId(), member);
            if (member.getEmailNormalized() != null) {
                membersByEmail.putIfAbsent(member.getEmailNormalized(), member);
            }
            if (member.getUserId() != null) {
                membersByUser.putIfAbsent(member.getUserId(), member);
            }
        }
        Map<Long, Org> orgsById = new LinkedHashMap<>();
        for (Org org : orgs) {
            orgsById.put(org.id(), org);
        }
        // Active participants, by roster row: their level is their answer.
        Map<Long, ParticipantRow> activeByMember = new HashMap<>();
        for (ParticipantRow row : participants) {
            if (row.participant().getParticipantStatus() == EsSmallGroupParticipant.Status.ACTIVE
                    && row.participant().getEsInitiativeMemberId() != null) {
                activeByMember.put(row.participant().getEsInitiativeMemberId(), row);
            }
        }

        List<Person> people = new ArrayList<>();
        Set<Long> coveredMembers = new HashSet<>();
        for (EsSmallGroupInvitation invitation : invitations) {
            EsInitiativeMember member = invitation.getEsInitiativeMemberId() != null
                    ? membersById.get(invitation.getEsInitiativeMemberId()) : null;
            if (member == null) {
                member = membersByEmail.get(invitation.getEmailNormalized());
            }
            if (member == null && invitation.getUserId() != null) {
                member = membersByUser.get(invitation.getUserId());
            }
            Reached reached = reached(invitation);
            Answer answer = Answer.of(invitation.getAnswer());
            LocalDateTime answeredAt = invitation.getAnsweredAt();
            if (member != null) {
                coveredMembers.add(member.getEsInitiativeMemberId());
                ParticipantRow active = activeByMember.get(member.getEsInitiativeMemberId());
                if (active != null) {
                    answer = level(active.participant());
                    if (answeredAt == null) {
                        answeredAt = active.participant().getCreatedAt();
                    }
                }
            }
            Long userId = invitation.getUserId() != null ? invitation.getUserId()
                    : member == null ? null : member.getUserId();
            people.add(person(name(invitation.getUserId(), member, names), invitation.getEmail(), member, orgsById,
                    reached, reachedAt(invitation, reached), answer, answeredAt,
                    sourceLabel(invitation.getSource()), userId == null ? null : kickoff.get(userId),
                    userId == null ? null : meetings.get(userId), userId == null ? null : invites.get(userId)));
        }
        for (ParticipantRow row : participants) {
            EsSmallGroupParticipant participant = row.participant();
            if (participant.getParticipantStatus() != EsSmallGroupParticipant.Status.ACTIVE
                    || coveredMembers.contains(participant.getEsInitiativeMemberId())) {
                continue;
            }
            EsInitiativeMember member = row.member();
            Long userId = member == null ? null : member.getUserId();
            people.add(person(name(userId, member, names),
                    member == null ? null : member.getEmail(), member, orgsById, Reached.ADDED,
                    participant.getCreatedAt(), level(participant), participant.getCreatedAt(), "Added by staff",
                    userId == null ? null : kickoff.get(userId), userId == null ? null : meetings.get(userId),
                    userId == null ? null : invites.get(userId)));
        }
        people.sort(Comparator.comparing((Person p) -> sortKey(p.organization()))
                .thenComparing(p -> sortKey(p.name() == null || p.name().isBlank() ? p.email() : p.name())));

        List<Organization> organizations = new ArrayList<>();
        for (Org org : orgs) {
            int contacts = 0;
            for (EsInitiativeMember member : members) {
                if (org.id().equals(member.getEsInitiativeOrganizationId())) {
                    contacts++;
                }
            }
            int reachedCount = 0;
            int answered = 0;
            Map<Answer, Integer> answers = new EnumMap<>(Answer.class);
            for (Person person : people) {
                if (!org.id().equals(person.orgId())) {
                    continue;
                }
                if (person.reached().reached()) {
                    reachedCount++;
                }
                if (person.answer() != Answer.NONE) {
                    answered++;
                    answers.merge(person.answer(), 1, Integer::sum);
                }
            }
            StringBuilder summary = new StringBuilder();
            for (Map.Entry<Answer, Integer> entry : answers.entrySet()) {
                summary.append(summary.length() == 0 ? "" : ", ").append(entry.getKey().label()).append(" ")
                        .append(entry.getValue());
            }
            OrgState state = answered > 0 ? OrgState.ANSWERED
                    : reachedCount > 0 ? OrgState.NO_ANSWER : OrgState.NEEDS_CONTACT;
            organizations.add(new Organization(org, contacts, reachedCount, answered, summary.toString(), state));
        }
        organizations.sort(Comparator.comparing((Organization o) -> o.state().ordinal())
                .thenComparing(o -> sortKey(o.org().name())));
        return new Report(people, organizations);
    }

    private static Person person(String name, String email, EsInitiativeMember member, Map<Long, Org> orgsById,
            Reached reached, LocalDateTime reachedAt, Answer answer, LocalDateTime answeredAt, String source,
            String kickoff, SmallGroupMeetingRules.Summary meetings, String invites) {
        Long orgId = member == null ? null : member.getEsInitiativeOrganizationId();
        Org org = orgId == null ? null : orgsById.get(orgId);
        Meetings state = answer == Answer.GROUP ? Meetings.of(meetings) : null;
        return new Person(name, email, org == null ? null : orgId, org == null ? null : org.name(),
                member == null || member.getMemberStatus() == null ? null : member.getMemberStatus().getLabel(),
                reached, reachedAt, answer, answeredAt, source, kickoff, state,
                state == null ? null : SmallGroupMeetingRules.organizerLabel(meetings),
                answer == Answer.GROUP ? invites : null);
    }

    private static Answer level(EsSmallGroupParticipant participant) {
        return participant.getParticipationLevel() == EsSmallGroupParticipant.Level.REVIEWER ? Answer.REVIEWER
                : Answer.GROUP;
    }

    private static String name(Long userId, EsInitiativeMember member, Map<Long, String> names) {
        String name = userId == null ? null : names.get(userId);
        if ((name == null || name.isBlank()) && member != null) {
            name = member.getUserId() == null ? null : names.get(member.getUserId());
            if (name == null || name.isBlank()) {
                name = PersonNames.join(member.getContactFirstName(), member.getContactLastName());
            }
        }
        return name == null ? "" : name;
    }

    static String sourceLabel(EsSmallGroupInvitation.Source source) {
        if (source == null) {
            return "";
        }
        return switch (source) {
            case CAMPAIGN -> "Invitation email";
            case STAFF_LINK -> "Personal link from staff";
            case SHARE_LINK -> "Shared link";
            case BANNER -> "Topic banner";
            case TOPIC_PAGE -> "Topic page";
            case PUBLIC_PAGE -> "Participation page";
        };
    }

    private static String sortKey(String value) {
        // People without an organization sort last.
        return value == null || value.isBlank() ? "￿" : value.toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------
    // Export (for Sabrina's Smartsheet)
    // ------------------------------------------------------------------

    private static final DateTimeFormatter CSV_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);

    static final List<String> PEOPLE_HEADERS = List.of("Name", "Email", "Organization", "Roster status", "Reached",
            "Reached on", "Answer", "Answered on", "Meetings", "Follow up", "How they came", "Kickoff round", "Meeting invites");
    static final List<String> ORG_HEADERS = List.of("Organization", "Roster status", "Contacts on roster",
            "Contacts reached", "Contacts answered", "Answers", "Coverage");

    public static String peopleCsv(List<Person> people, java.time.ZoneId zone) {
        StringBuilder csv = new StringBuilder();
        line(csv, PEOPLE_HEADERS);
        for (Person p : people) {
            line(csv, List.of(nz(p.name()), nz(p.email()), nz(p.organization()), nz(p.rosterStatus()),
                    p.reached().label(), date(p.reachedAt(), zone), p.answer().label(), date(p.answeredAt(), zone),
                    nz(p.meetingsDetail()), p.answer().followUp() ? "Yes" : "No", nz(p.source()), nz(p.kickoff()), nz(p.invites())));
        }
        return csv.toString();
    }

    public static String organizationsCsv(List<Organization> organizations) {
        StringBuilder csv = new StringBuilder();
        line(csv, ORG_HEADERS);
        for (Organization o : organizations) {
            line(csv, List.of(nz(o.org().name()), nz(o.org().rosterStatus()), String.valueOf(o.contacts()),
                    String.valueOf(o.reached()), String.valueOf(o.answered()), o.answers(), o.state().label()));
        }
        return csv.toString();
    }

    /** {@code <group>-coverage-<what>-<yyyy-MM-dd>.csv}, filesystem-safe. */
    public static String fileName(String groupName, String what, java.time.LocalDate date) {
        String slug = groupName == null ? "" : groupName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.length() > 60) {
            slug = slug.substring(0, 60).replaceAll("-+$", "");
        }
        return (slug.isEmpty() ? "small-group" : slug) + "-coverage-" + what + "-" + CSV_DATE.format(date) + ".csv";
    }

    /** A stored time as the day it was in the zone. */
    private static String date(LocalDateTime value, java.time.ZoneId zone) {
        return value == null ? ""
                : CSV_DATE.format(value.atZone(java.time.ZoneId.systemDefault()).withZoneSameInstant(zone));
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private static void line(StringBuilder csv, List<String> fields) {
        for (int i = 0; i < fields.size(); i++) {
            csv.append(i == 0 ? "" : ",").append(TopicFollowerCsv.escapeField(fields.get(i)));
        }
        csv.append("\r\n");
    }
}
