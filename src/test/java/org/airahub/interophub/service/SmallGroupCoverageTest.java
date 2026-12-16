package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.service.SmallGroupCoverage.Answer;
import org.airahub.interophub.service.SmallGroupCoverage.OrgState;
import org.airahub.interophub.service.SmallGroupCoverage.Person;
import org.airahub.interophub.service.SmallGroupCoverage.Reached;
import org.junit.jupiter.api.Test;

class SmallGroupCoverageTest {

    private static final LocalDateTime DAY = LocalDateTime.of(2026, 12, 16, 15, 0);

    @Test
    void theFurthestStepWinsForReached() {
        EsSmallGroupInvitation invitation = invitation("a@example.org", null);
        assertEquals(Reached.NOT_YET, SmallGroupCoverage.reached(invitation));
        invitation.setInvitedAt(DAY);
        assertEquals(Reached.EMAILED, SmallGroupCoverage.reached(invitation));
        invitation.setRemindedAt(DAY.plusDays(3));
        assertEquals(Reached.REMINDED, SmallGroupCoverage.reached(invitation));
        invitation.setBouncedAt(DAY.plusDays(3));
        assertEquals(Reached.BOUNCED, SmallGroupCoverage.reached(invitation));
        invitation.setFirstSeenAt(DAY.plusDays(4));
        assertEquals(Reached.SAW, SmallGroupCoverage.reached(invitation));
        assertEquals(DAY.plusDays(4), SmallGroupCoverage.reachedAt(invitation, Reached.SAW));
    }

    @Test
    void peopleAndOrganizationsAreCovered() {
        EsInitiativeMember ann = member(1L, "ann@state.gov", 10L, "Ann", "Lee");
        EsInitiativeMember bob = member(2L, "bob@state.gov", 10L, "Bob", "Day");
        EsInitiativeMember cat = member(3L, "cat@school.org", 20L, "Cat", "Ray");
        EsInitiativeMember dee = member(4L, "dee@clinic.org", 30L, "Dee", "Fox");

        EsSmallGroupInvitation annInvite = invitation("ann@state.gov", null);
        annInvite.setInvitedAt(DAY);
        annInvite.setAnswer(EsSmallGroupInvitation.Answer.FOLLOWING);
        annInvite.setAnsweredAt(DAY.plusDays(1));
        EsSmallGroupInvitation catInvite = invitation("cat@school.org", 3L);
        catInvite.setInvitedAt(DAY);
        EsSmallGroupInvitation stranger = invitation("x@example.org", null);
        stranger.setInvitedAt(DAY);
        stranger.setBouncedAt(DAY);

        // Bob joined as a reviewer without an invitation.
        EsSmallGroupParticipant bobJoined = new EsSmallGroupParticipant();
        bobJoined.setEsInitiativeMemberId(2L);
        bobJoined.setParticipantStatus(EsSmallGroupParticipant.Status.ACTIVE);
        bobJoined.setParticipationLevel(EsSmallGroupParticipant.Level.REVIEWER);

        SmallGroupCoverage.Report report = SmallGroupCoverage.build(List.of(annInvite, catInvite, stranger),
                List.of(new SmallGroupCoverage.ParticipantRow(bobJoined, bob)), List.of(ann, bob, cat, dee),
                List.of(new SmallGroupCoverage.Org(10L, "State Health", "Committed"),
                        new SmallGroupCoverage.Org(20L, "School", "Contacted"),
                        new SmallGroupCoverage.Org(30L, "Clinic", "Prospect")),
                Map.of());

        assertEquals(4, report.people().size());
        Person annRow = find(report.people(), "ann@state.gov");
        assertEquals("Ann Lee", annRow.name());
        assertEquals("State Health", annRow.organization());
        assertEquals(Answer.FOLLOWING, annRow.answer());
        Person bobRow = find(report.people(), "bob@state.gov");
        assertEquals(Reached.ADDED, bobRow.reached());
        assertEquals(Answer.REVIEWER, bobRow.answer());
        Person strangerRow = find(report.people(), "x@example.org");
        assertEquals(Reached.BOUNCED, strangerRow.reached());
        assertEquals(null, strangerRow.organization());

        // Follow-up: Ann (following), Cat and the stranger (no answer).
        assertEquals(3, report.followUps());
        assertEquals(1, report.reachedCounts().get(Reached.BOUNCED));

        Map<String, SmallGroupCoverage.Organization> orgs = new java.util.HashMap<>();
        for (SmallGroupCoverage.Organization organization : report.organizations()) {
            orgs.put(organization.org().name(), organization);
        }
        assertEquals(OrgState.ANSWERED, orgs.get("State Health").state());
        assertEquals(2, orgs.get("State Health").contacts());
        assertEquals("Reviewer 1, Following 1", orgs.get("State Health").answers());
        assertEquals(OrgState.NO_ANSWER, orgs.get("School").state());
        assertEquals(OrgState.NEEDS_CONTACT, orgs.get("Clinic").state());
        // Needs a contact sorts first.
        assertEquals("Clinic", report.organizations().get(0).org().name());
    }

    @Test
    void groupMembersShowTheirMeetingAnswersAndTwoOrMoreMissedIsFlagged() {
        EsInitiativeMember ann = member(1L, "ann@state.gov", 10L, "Ann", "Lee");
        ann.setUserId(101L);
        EsInitiativeMember bob = member(2L, "bob@state.gov", 10L, "Bob", "Day");
        bob.setUserId(102L);
        EsInitiativeMember cat = member(3L, "cat@school.org", 20L, "Cat", "Ray");
        cat.setUserId(103L);
        List<SmallGroupCoverage.ParticipantRow> rows = List.of(
                new SmallGroupCoverage.ParticipantRow(participant(1L, EsSmallGroupParticipant.Level.GROUP), ann),
                new SmallGroupCoverage.ParticipantRow(participant(2L, EsSmallGroupParticipant.Level.GROUP), bob),
                new SmallGroupCoverage.ParticipantRow(participant(3L, EsSmallGroupParticipant.Level.REVIEWER), cat));
        Map<Long, SmallGroupMeetingRules.Summary> meetings = Map.of(
                101L, new SmallGroupMeetingRules.Summary(6, 3, 3, 0),
                102L, new SmallGroupMeetingRules.Summary(6, 6, 0, 0),
                103L, new SmallGroupMeetingRules.Summary(6, 0, 0, 6));
        SmallGroupCoverage.Report report = SmallGroupCoverage.build(List.of(), rows, List.of(ann, bob, cat),
                List.of(), Map.of(), Map.of(), meetings);
        Person annRow = find(report.people(), "ann@state.gov");
        assertEquals(SmallGroupCoverage.Meetings.MISS_MANY, annRow.meetings());
        assertEquals("Can't attend 3 of 6", annRow.meetingsDetail());
        assertEquals(SmallGroupCoverage.Meetings.ALL, find(report.people(), "bob@state.gov").meetings());
        // Reviewers aren't asked about the meetings.
        assertEquals(null, find(report.people(), "cat@school.org").meetings());
        assertEquals(Map.of(SmallGroupCoverage.Meetings.MISS_MANY, 1, SmallGroupCoverage.Meetings.ALL, 1),
                report.meetingCounts());
        assertEquals(SmallGroupCoverage.Meetings.MISS_ONE,
                SmallGroupCoverage.Meetings.of(new SmallGroupMeetingRules.Summary(6, 4, 1, 1)));
        assertEquals(SmallGroupCoverage.Meetings.NOT_ANSWERED,
                SmallGroupCoverage.Meetings.of(new SmallGroupMeetingRules.Summary(6, 4, 0, 2)));
        assertEquals(null, SmallGroupCoverage.Meetings.of(new SmallGroupMeetingRules.Summary(0, 0, 0, 0)));
    }

    private static EsSmallGroupParticipant participant(Long memberId, EsSmallGroupParticipant.Level level) {
        EsSmallGroupParticipant participant = new EsSmallGroupParticipant();
        participant.setEsInitiativeMemberId(memberId);
        participant.setParticipantStatus(EsSmallGroupParticipant.Status.ACTIVE);
        participant.setParticipationLevel(level);
        return participant;
    }

    @Test
    void theExportHasAHeaderAndOneLinePerPerson() {
        Person person = new Person("Ann Lee", "ann@state.gov", 10L, "State Health, Indiana", "Joined",
                Reached.EMAILED, DAY, Answer.NONE, null, "Invitation email");
        String csv = SmallGroupCoverage.peopleCsv(List.of(person), ZoneId.of("UTC"));
        String[] lines = csv.split("\r\n");
        assertEquals(2, lines.length);
        assertTrue(lines[0].startsWith("Name,Email,Organization,Roster status,Reached,Reached on,Answer"));
        assertTrue(lines[1].contains("\"State Health, Indiana\""));
        assertTrue(lines[1].contains("Emailed,2026-12-16,No answer yet,,,Yes,"));
        assertTrue(lines[0].contains(",Answered on,Meetings,Follow up,"));
        assertTrue(lines[0].endsWith(",How they came,Kickoff round,Meeting invites"));
        String withKickoff = SmallGroupCoverage.peopleCsv(List.of(new Person("Ann Lee", "ann@state.gov", 10L,
                "State Health, Indiana", "Joined", Reached.EMAILED, DAY, Answer.REVIEWER, DAY, "Invitation email",
                "Not started")), ZoneId.of("UTC"));
        assertTrue(withKickoff.split("\r\n")[1].endsWith(",Invitation email,Not started,"));
        assertEquals("technical-small-work-group-jan-2027-coverage-people-2026-12-16.csv",
                SmallGroupCoverage.fileName("Technical Small Work Group - Jan 2027", "people",
                        java.time.LocalDate.of(2026, 12, 16)));
    }

    private static Person find(List<Person> people, String email) {
        return people.stream().filter(p -> email.equals(p.email())).findFirst().orElseThrow();
    }

    private static EsSmallGroupInvitation invitation(String email, Long memberId) {
        EsSmallGroupInvitation invitation = new EsSmallGroupInvitation();
        invitation.setEmail(email);
        invitation.setEmailNormalized(email);
        invitation.setEsInitiativeMemberId(memberId);
        invitation.setSource(EsSmallGroupInvitation.Source.CAMPAIGN);
        return invitation;
    }

    private static EsInitiativeMember member(Long id, String email, Long orgId, String first, String last) {
        EsInitiativeMember member = new EsInitiativeMember();
        member.setEsInitiativeMemberId(id);
        member.setEmail(email);
        member.setEmailNormalized(email);
        member.setEsInitiativeOrganizationId(orgId);
        member.setContactFirstName(first);
        member.setContactLastName(last);
        member.setMemberStatus(EsInitiativeMember.MemberStatus.JOINED);
        return member;
    }
}
