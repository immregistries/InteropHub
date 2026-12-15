package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.airahub.interophub.model.EsInitiativeMember.MemberStatus;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Candidate;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Choice;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Facts;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Result;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Skip;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Source;
import org.junit.jupiter.api.Test;

class SmallGroupCampaignAudienceTest {

    /** Facts keyed by email: each set names the people it is true for. */
    private static Facts facts(Set<String> runs, Set<String> answered, Set<String> optedOut, Set<String> unfollowed,
            Set<String> invited) {
        return new Facts() {
            public boolean runsInitiative(Long userId, String email) {
                return runs.contains(email);
            }

            public boolean answered(Long userId, String email) {
                return answered.contains(email);
            }

            public boolean optedOutOfAllEmail(String email) {
                return optedOut.contains(email);
            }

            public boolean unfollowedGroup(Long userId, String email) {
                return unfollowed.contains(email);
            }

            public boolean alreadyInvited(Long userId, String email) {
                return invited.contains(email);
            }
        };
    }

    private static final Facts NOTHING = facts(Set.of(), Set.of(), Set.of(), Set.of(), Set.of());

    private static Candidate topic(String email) {
        return new Candidate(Source.TOPIC, email, null, null, null, null, false);
    }

    private static Candidate roster(String email) {
        return new Candidate(Source.ROSTER, email, null, 5L, "Pat", "Lee", false);
    }

    @Test
    void peopleAreMergedByEmailAndTheFirstSourceKeepsThem() {
        Result result = SmallGroupCampaignAudience.resolve(List.of(topic("Pat@Example.org"), roster("pat@example.org"),
                new Candidate(Source.INDIVIDUAL, "lee@example.org", null, null, null, null, false)), NOTHING);
        assertEquals(2, result.recipients().size());
        assertEquals(Source.TOPIC, result.recipients().get(0).source());
        assertEquals(Map.of(Source.TOPIC, 1, Source.INDIVIDUAL, 1), result.bySource());
        assertNull(result.skippedSentence());
    }

    @Test
    void theLeftOutAreCountedByReasonInOrder() {
        Facts facts = facts(Set.of("boss@example.org"), Set.of("a@example.org", "b@example.org"),
                Set.of("c@example.org"), Set.of("d@example.org"), Set.of("e@example.org", "a@example.org"));
        Result result = SmallGroupCampaignAudience.resolve(List.of(topic("boss@example.org"), topic("a@example.org"),
                topic("b@example.org"), topic("c@example.org"), topic("d@example.org"), topic("e@example.org"),
                topic("f@example.org"), roster(null), topic("not-an-email")), facts);
        assertEquals(1, result.recipients().size());
        assertEquals("f@example.org", result.recipients().get(0).email());
        assertEquals(2, result.skipped().get(Skip.ANSWERED));
        assertEquals(1, result.skipped().get(Skip.INVITED));
        assertEquals("1 has no email address, 1 not an email address, 1 runs this initiative, 2 already answered,"
                + " 1 opted out of email, 1 unfollowed, 1 already invited", result.skippedSentence());
        assertEquals(8, result.skippedTotal());
    }

    @Test
    void anActiveFollowOutweighsAnUnfollowedOneOfAnotherChosenTopic() {
        Candidate unfollowed = new Candidate(Source.TOPIC, "pat@example.org", null, null, null, null, true);
        assertEquals(Skip.UNFOLLOWED, SmallGroupCampaignAudience.skip(unfollowed, NOTHING));
        Result result = SmallGroupCampaignAudience.resolve(List.of(unfollowed, topic("pat@example.org")), NOTHING);
        assertEquals(1, result.recipients().size());
    }

    @Test
    void emailsCanBeTypedOnLinesOrWithCommas() {
        assertEquals(List.of("a@example.org", "b@example.org", "c@example.org"),
                SmallGroupCampaignAudience.parseEmails("a@example.org, b@example.org\n<c@example.org>; A@example.org"));
        assertTrue(SmallGroupCampaignAudience.parseEmails("  ").isEmpty());
    }

    @Test
    void theChoiceIsStoredAsJsonAndPeopleCanBeAddedLater() {
        Choice choice = new Choice(List.of(77L, 70L, 77L), Set.of(MemberStatus.PROSPECT, MemberStatus.INVITED),
                List.of("a@example.org"));
        Choice back = Choice.fromJson(choice.toJson());
        assertEquals(List.of(77L, 70L), back.topicIds());
        assertEquals(Set.of(MemberStatus.PROSPECT, MemberStatus.INVITED), back.statuses());
        assertEquals(List.of("a@example.org", "b@example.org"),
                back.withEmails(List.of("A@example.org", "b@example.org")).emails());
        assertTrue(Choice.fromJson(null).isEmpty());
        assertEquals(List.of("a@example.org"),
                new Choice(List.of(), Set.of(), List.of(" a@example.org ", "nope")).withoutBadEmails().emails());
    }
}
