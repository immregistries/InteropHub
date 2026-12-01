package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PersonPickerTest {

    @Test
    void privateSpaceRuleBlocksNonAdminsAndAsksAdminsToConfirm() {
        assertEquals(PersonPicker.SpaceAccess.MEMBER, PersonPicker.spaceAccess(false, false, false));
        assertEquals(PersonPicker.SpaceAccess.MEMBER, PersonPicker.spaceAccess(true, true, false));
        assertEquals(PersonPicker.SpaceAccess.BLOCKED, PersonPicker.spaceAccess(true, false, false));
        assertEquals(PersonPicker.SpaceAccess.CONFIRM, PersonPicker.spaceAccess(true, false, true));
        assertEquals(PersonPicker.SpaceAccess.MEMBER, PersonPicker.spaceAccess(true, true, true));
    }

    @Test
    void confirmTextNamesThePersonAndTheWholeSpace() {
        assertEquals("This gives Ada Lovelace access to the entire AIRA Business Operations topic space,"
                + " not just this topic.", PersonPicker.spaceConfirmText("Ada Lovelace", "AIRA Business Operations"));
    }

    @Test
    void contactDetailsFollowTheContextPermission() {
        assertTrue(PersonPicker.mayShowContactDetails(true));
        assertFalse(PersonPicker.mayShowContactDetails(false));
    }

    @Test
    void everyQueryWordMustMatchSomeField() {
        List<String> words = PersonPicker.queryWords("  Ada   LOVE ");
        assertEquals(List.of("ada", "love"), words);
        assertEquals("love", PersonPicker.databaseWord(words));
        assertTrue(PersonPicker.matchesAll(words, "Ada", "Lovelace", null, "ada@example.org"));
        assertFalse(PersonPicker.matchesAll(words, "Ada", "Byron", null));
        assertFalse(PersonPicker.matchesAll(List.of(), "Ada"));
    }

    @Test
    void parseReadsPersonGroupsInOrderAndDropsEmptiesAndDuplicates() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("person.3.email", new String[] {" new@example.org "});
        params.put("person.3.firstName", new String[] {"New"});
        params.put("person.3.lastName", new String[] {"Person"});
        params.put("person.3.organization", new String[] {"Example Org"});
        params.put("person.3.spaceConfirm", new String[] {"1"});
        params.put("person.1.userId", new String[] {"42"});
        params.put("person.1.email", new String[] {"ada@example.org"});
        params.put("person.2.firstName", new String[] {"No email or id"});
        params.put("person.4.email", new String[] {"NEW@example.org"});
        params.put("person.5.userId", new String[] {"42"});
        params.put("person.x.userId", new String[] {"7"});
        params.put("reason", new String[] {"ignored"});

        List<PersonPicker.Person> people = PersonPicker.parse(params);

        assertEquals(2, people.size());
        assertEquals(42L, people.get(0).userId());
        assertFalse(people.get(0).spaceConfirmed());
        PersonPicker.Person fresh = people.get(1);
        assertNull(fresh.userId());
        assertEquals("new@example.org", fresh.email());
        assertEquals("New", fresh.firstName());
        assertEquals("Person", fresh.lastName());
        assertEquals("Example Org", fresh.organization());
        assertTrue(fresh.spaceConfirmed());
        assertEquals("New Person", fresh.label());
    }

    @Test
    void parseNeverKeepsAnEmailAsAName() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("person.0.email", new String[] {"ada@example.org"});
        params.put("person.0.firstName", new String[] {"ada@example.org"});
        PersonPicker.Person person = PersonPicker.parse(params).get(0);
        assertNull(person.firstName());
        assertEquals("ada@example.org", person.label());
    }

    @Test
    void summarizeCountsAddedAndNamesEveryoneElse() {
        String message = PersonPicker.summarize(List.of(
                new PersonPicker.Outcome("Ada Lovelace", PersonPicker.AddStatus.READY, null),
                new PersonPicker.Outcome("Grace Hopper", PersonPicker.AddStatus.READY, null),
                new PersonPicker.Outcome("Alan Turing", PersonPicker.AddStatus.ALREADY_IN, null),
                new PersonPicker.Outcome("Bob Ray", PersonPicker.AddStatus.BLOCKED,
                        "not in this private topic space; ask a space admin")),
                "Follows this topic");
        assertEquals("Added 2 people. Already follows this topic: Alan Turing."
                + " Not added: Bob Ray (not in this private topic space; ask a space admin).", message);
        assertEquals("Added 1 person.", PersonPicker.summarize(List.of(
                new PersonPicker.Outcome("Ada", PersonPicker.AddStatus.READY, null)), "Member of this space"));
        assertNull(PersonPicker.summarize(List.of(), "x"));
    }
}
