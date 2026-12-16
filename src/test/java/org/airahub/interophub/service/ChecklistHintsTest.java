package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChecklistHintsTest {

    @Test
    void eachInitiativeCheck() {
        ChecklistHints.Facts facts = new ChecklistHints.Facts(
                InitiativeRosterRules.summarize(List.of("CONSULTANT", "JURISDICTION", "EHR")),
                2, true, 1);
        assertEquals("3 committed organizations. Jurisdiction: yes. At least 3: yes.",
                ChecklistHints.hint("org-representation", facts));
        assertEquals("2 interested or committed organizations need a contact.",
                ChecklistHints.hint("orgs-need-contact", facts));
        assertEquals("The primary topic has a Champion.", ChecklistHints.hint("topic-champion", facts));
        assertEquals("1 joined member doesn't follow the primary topic.",
                ChecklistHints.hint("members-follow-primary-topic", facts));
    }

    @Test
    void clearChecksAndUnknownCodes() {
        ChecklistHints.Facts facts = new ChecklistHints.Facts(
                InitiativeRosterRules.summarize(List.of("CONSULTANT")), 0, false, 0);
        assertEquals("1 committed organization. Jurisdiction: not yet. At least 3: not yet.",
                ChecklistHints.hint("org-representation", facts));
        assertEquals("Interested and committed organizations have a joined contact.",
                ChecklistHints.hint("orgs-need-contact", facts));
        assertEquals("The primary topic has no Champion.", ChecklistHints.hint("topic-champion", facts));
        assertEquals("Joined members follow the primary topic.",
                ChecklistHints.hint("members-follow-primary-topic", facts));
        assertNull(ChecklistHints.hint("series-exists", facts));
        assertNull(ChecklistHints.hint("notes-finalized", facts));
        assertNull(ChecklistHints.hint("not-a-check", facts));
        assertNull(ChecklistHints.hint(null, facts));
    }

    @Test
    void theKickoffRoundCheckAndItsLink() {
        ChecklistHints.GroupSignals base = new ChecklistHints.GroupSignals(true, true, 0, 0, true, 3, 0, 0, 0, true,
                true);
        assertNull(ChecklistHints.hint("kickoff-review-round", group(base)), "no facts, no hint");

        ChecklistHints.Facts noGuide = group(base.withKickoff(new ChecklistHints.Kickoff(null, null, null, 0)));
        assertEquals("Link the group's Topic Reference to this Small Group first (Edit details).",
                ChecklistHints.hint("kickoff-review-round", noGuide));
        assertNull(ChecklistHints.link("kickoff-review-round", noGuide));

        String setup = "/es/topic-guide-reviews/77?document=in-plan&smallGroup=4&level=both";
        ChecklistHints.Facts none = group(base.withKickoff(new ChecklistHints.Kickoff(setup, null, null, 0)));
        assertEquals("No review round on the group's Topic Reference draws on this Small Group yet.",
                ChecklistHints.hint("kickoff-review-round", none));
        assertEquals(new ChecklistHints.Link("Set up the kickoff round", setup),
                ChecklistHints.link("kickoff-review-round", none));

        ChecklistHints.Facts open = group(base.withKickoff(
                new ChecklistHints.Kickoff("/es/topic-guide-reviews/77?document=in-plan", 2, "OPEN", 1)));
        assertEquals("Round 2 is open, with 1 reviewer.", ChecklistHints.hint("kickoff-review-round", open));
        assertEquals("Open review rounds", ChecklistHints.link("kickoff-review-round", open).label());
        assertEquals("Round 2 is planned, with 5 reviewers so far.", ChecklistHints.hint("kickoff-review-round",
                group(base.withKickoff(new ChecklistHints.Kickoff("/x", 2, "PLANNED", 5)))));
        assertNull(ChecklistHints.link("series-exists", open), "only the kickoff check has a link");
    }

    private static ChecklistHints.Facts group(ChecklistHints.GroupSignals signals) {
        return new ChecklistHints.Facts(InitiativeRosterRules.summarize(List.of()), 0, true, 0, signals);
    }
}
