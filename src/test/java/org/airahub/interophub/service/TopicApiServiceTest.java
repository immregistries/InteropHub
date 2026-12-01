package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsTopic;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class TopicApiServiceTest {

    private static JSONObject body(String json) {
        return new JSONObject(json);
    }

    private static String updatedAt(EsTopic topic) {
        return ApiTime.format(topic.getUpdatedAt());
    }

    // ------------------------------------------------------------- reads

    @Test
    void listSpacesShowsOnlyVisibleSpacesWithCreateRight() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.addTopic(2, "b", "B", fake.open, EsTopic.EsTopicStatus.RETIRED);

        JSONArray spaces = fake.service.listSpaces(fake.user).getJSONArray("topicSpaces");
        assertEquals(1, spaces.length());
        JSONObject open = spaces.getJSONObject(0);
        assertEquals("open", open.getString("spaceCode"));
        assertEquals(1, open.getLong("topicCount"));
        assertFalse(open.getBoolean("canCreateTopics"));

        fake.adminOfOpen = true;
        assertTrue(fake.service.listSpaces(fake.user).getJSONArray("topicSpaces").getJSONObject(0)
                .getBoolean("canCreateTopics"));
    }

    @Test
    void hiddenSpaceIsNotFound() {
        FakeTopicApi fake = new FakeTopicApi();
        GuideApiException ex = assertThrows(GuideApiException.class, () -> fake.service.space(fake.user, "hidden"));
        assertEquals(404, ex.getStatus());
        assertThrows(GuideApiException.class, () -> fake.service.listTopics(fake.user, "hidden", null, null, null));
    }

    @Test
    void spaceGivesVocabulary() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic topic = fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        topic.setTopicType("Standard");
        topic.setPolicyStatus("Draft");

        JSONObject space = fake.service.space(fake.user, "open");
        assertEquals("Idea", space.getJSONArray("stages").getJSONObject(0).getString("name"));
        assertEquals("Standard", space.getJSONArray("paths").getJSONObject(0).getString("name"));
        assertEquals("North", space.getJSONArray("neighborhoods").getJSONObject(0).getString("name"));
        assertEquals(List.of("Standard"), space.getJSONArray("topicTypesInUse").toList());
        assertEquals(List.of("Draft"), space.getJSONArray("policyStatusesInUse").toList());
    }

    @Test
    void listTopicsDefaultsToActiveAndMatchesEveryQueryWord() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic site = fake.addTopic(1, "site-directory", "National Vaccination Site Directory", fake.open,
                EsTopic.EsTopicStatus.ACTIVE);
        site.setSearchKeywords("locator clinics");
        fake.addTopic(2, "old-site", "Old Site List", fake.open, EsTopic.EsTopicStatus.RETIRED);
        fake.addTopic(3, "other", "Other", fake.open, EsTopic.EsTopicStatus.ACTIVE);

        JSONArray all = fake.service.listTopics(fake.user, "open", null, null, null).getJSONArray("topics");
        assertEquals(2, all.length());

        JSONArray found = fake.service.listTopics(fake.user, "open", null, "SITE clinics", null)
                .getJSONArray("topics");
        assertEquals(1, found.length());
        JSONObject row = found.getJSONObject(0);
        assertEquals(1, row.getLong("topicId"));
        assertEquals("Idea", row.getString("stage"));
        assertEquals("https://hub.example/es/topic/1", row.getString("url"));
        assertEquals(updatedAt(site), row.getString("updatedAt"));

        assertEquals(2, fake.service.listTopics(fake.user, "open", "all", "site", null)
                .getJSONArray("topics").length());
        GuideApiException bad = assertThrows(GuideApiException.class,
                () -> fake.service.listTopics(fake.user, "open", "GONE", null, null));
        assertEquals("status", bad.getField());
    }

    @Test
    void listTopicsFiltersByUpdatedSince() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        String after = ApiTime.format(fake.topics.get(0).getUpdatedAt().plusSeconds(1));
        assertEquals(0, fake.service.listTopics(fake.user, "open", null, null, after).getJSONArray("topics").length());
        assertThrows(GuideApiException.class, () -> fake.service.listTopics(fake.user, "open", null, null, "yesterday"));
    }

    @Test
    void getTopicByCodeOrIdWithEditorsAndVisibleRelationshipsOnly() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.addTopic(7, "seven", "Seven", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.addTopic(8, "eight", "Eight", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.addTopic(9, "secret", "Secret", fake.hidden, EsTopic.EsTopicStatus.ACTIVE);
        fake.relationships.add(new TopicApiService.Relationship("DEPENDS_ON", true, "depends on", 8));
        fake.relationships.add(new TopicApiService.Relationship("RELATED_TO", false, "related to", 9));

        JSONObject byCode = fake.service.topic(fake.user, "seven");
        JSONObject byId = fake.service.topic(fake.user, "7");
        assertEquals(byCode.toString(), byId.toString());
        assertEquals(7, byCode.getLong("topicId"));
        assertFalse(byCode.getBoolean("canEdit"));
        assertEquals("Pat Champion", byCode.getJSONArray("editors").getJSONObject(0).getString("displayName"));
        JSONArray relationships = byCode.getJSONArray("relationships");
        assertEquals(1, relationships.length());
        assertEquals("eight", relationships.getJSONObject(0).getString("topicCode"));
        assertEquals(8, relationships.getJSONObject(0).getLong("topicId"));

        assertEquals(404, assertThrows(GuideApiException.class, () -> fake.service.topic(fake.user, "secret"))
                .getStatus());
        assertEquals(404, assertThrows(GuideApiException.class, () -> fake.service.topic(fake.user, "9"))
                .getStatus());
    }

    // ------------------------------------------------------------- create

    @Test
    void readerWhoIsNotSpaceAdminCannotCreate() {
        FakeTopicApi fake = new FakeTopicApi();
        GuideApiException ex = assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"new\",\"topicName\":\"New\"}"), false));
        assertEquals(403, ex.getStatus());
        assertTrue(fake.writes.isEmpty());
    }

    @Test
    void championOfATopicCannotCreate() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.addTopic(1, "mine", "Mine", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.editableTopicIds.add(1L);
        assertEquals(403, assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L, "open",
                body("{\"topicCode\":\"new\",\"topicName\":\"New\"}"), false)).getStatus());
    }

    @Test
    void inactiveSpaceCannotReceiveTopics() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.adminOfOpen = true;
        fake.open.setIsActive(false);
        GuideApiException ex = assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"new\",\"topicName\":\"New\"}"), false));
        assertEquals("invalid_state", ex.getError());
    }

    @Test
    void dryRunCreateSavesNothingAndRealCreateReturnsTopicId() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.adminOfOpen = true;
        fake.nextChanges = Map.of("topicName", Map.of("old", JSONObject.NULL, "new", "New"),
                "priorityIis", Map.of("old", JSONObject.NULL, "new", 0));

        JSONObject dry = fake.service.create(fake.user, 5L, "open",
                body("{\"topicCode\":\"new-one\",\"topicName\":\"New\",\"neighborhoods\":[\"North\"]}"), true);
        assertTrue(dry.getBoolean("dryRun"));
        assertEquals(List.of("create-dry"), fake.writes);
        assertTrue(dry.getJSONObject("changes").has("topicName"));
        assertFalse(dry.getJSONObject("changes").has("priorityIis"), "priorities are not part of the API");
        assertEquals(List.of("North"), fake.lastFields.get("neighborhoods"));

        JSONObject created = fake.service.create(fake.user, 5L, "open",
                body("{\"topicCode\":\"new-one\",\"topicName\":\"New\"}"), false);
        assertEquals(500, created.getJSONObject("topic").getLong("topicId"));
        assertEquals(5L, fake.lastTokenId);
    }

    @Test
    void duplicateTopicCodeInAnotherSpaceIsRefused() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.adminOfOpen = true;
        fake.addTopic(9, "taken", "Secret", fake.hidden, EsTopic.EsTopicStatus.ACTIVE);
        GuideApiException ex = assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"taken\",\"topicName\":\"New\"}"), true));
        assertEquals(409, ex.getStatus());
        assertEquals("duplicate", ex.getError());
        assertFalse(ex.getMessage().contains("Secret"), "a topic the caller cannot see is not named");
    }

    @Test
    void createRejectsUnknownFieldsAndBadCodes() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.adminOfOpen = true;
        assertEquals("priorityIis", assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"x\",\"topicName\":\"X\",\"priorityIis\":\"3\"}"), true)).getField());
        assertEquals("topicCode", assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"has space\",\"topicName\":\"X\"}"), true)).getField());
        assertEquals("topicName", assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"x\"}"), true)).getField());
        assertEquals("stage", assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"x\",\"topicName\":\"X\",\"stage\":5}"), true)).getField());
    }

    @Test
    void nameResolutionErrorsKeepTheirField() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.adminOfOpen = true;
        fake.nextFailure = new TopicEditService.ValidationException("stage", "No stage named 'Monitor' in Topic Space open.");
        GuideApiException ex = assertThrows(GuideApiException.class, () -> fake.service.create(fake.user, 5L,
                "open", body("{\"topicCode\":\"x\",\"topicName\":\"X\",\"stage\":\"Monitor\"}"), true));
        assertEquals("invalid_field", ex.getError());
        assertEquals("stage", ex.getField());
    }

    // ------------------------------------------------------------- update

    @Test
    void readerCannotUpdate() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic topic = fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        GuideApiException ex = assertThrows(GuideApiException.class, () -> fake.service.update(fake.user, 5L, "a",
                body("{\"expectedUpdatedAt\":\"" + updatedAt(topic) + "\",\"topicSummary\":\"x\"}"), false));
        assertEquals(403, ex.getStatus());
        assertTrue(fake.writes.isEmpty());
    }

    @Test
    void championCanUpdateTheirTopic() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic topic = fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.editableTopicIds.add(1L);
        fake.nextChanges = Map.of("topicSummary", Map.of("old", JSONObject.NULL, "new", "x"));
        JSONObject result = fake.service.update(fake.user, 5L, "a",
                body("{\"expectedUpdatedAt\":\"" + updatedAt(topic) + "\",\"topicSummary\":\"x\"}"), false);
        assertEquals(List.of("update-dry", "update"), fake.writes);
        assertEquals(5L, fake.lastTokenId);
        assertEquals("x", result.getJSONObject("changes").getJSONObject("topicSummary").getString("new"));
    }

    @Test
    void staleExpectedUpdatedAtIsAConflictWithCurrentValues() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic topic = fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.adminOfOpen = true;
        String stale = ApiTime.format(topic.getUpdatedAt().minusMinutes(5));
        GuideApiException ex = assertThrows(GuideApiException.class, () -> fake.service.update(fake.user, 5L, "a",
                body("{\"expectedUpdatedAt\":\"" + stale + "\",\"topicSummary\":\"x\"}"), false));
        assertEquals(409, ex.getStatus());
        assertNotNull(ex.getCurrentJson());
        assertEquals(updatedAt(topic), new JSONObject(ex.getCurrentJson()).getString("updatedAt"));
        assertTrue(fake.writes.isEmpty());
    }

    @Test
    void expectedUpdatedAtMatchesAtMillisecondPrecision() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic topic = fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.adminOfOpen = true;
        // Stored with microseconds; the API shows milliseconds. The writer checks it gets the stored value.
        fake.service.update(fake.user, 5L, "a",
                body("{\"expectedUpdatedAt\":\"" + updatedAt(topic) + "\",\"topicSummary\":\"x\"}"), true);
        assertEquals(List.of("update-dry"), fake.writes);
    }

    @Test
    void updateWithNoDifferenceSavesNothing() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic topic = fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.adminOfOpen = true;
        JSONObject result = fake.service.update(fake.user, 5L, "a",
                body("{\"expectedUpdatedAt\":\"" + updatedAt(topic) + "\",\"topicName\":\"A\"}"), false);
        assertEquals(List.of("update-dry"), fake.writes);
        assertTrue(result.getJSONObject("changes").isEmpty());
    }

    @Test
    void updateNeedsExpectedUpdatedAtAndRefusesCodeOrSpaceChanges() {
        FakeTopicApi fake = new FakeTopicApi();
        fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.adminOfOpen = true;
        assertEquals("expectedUpdatedAt", assertThrows(GuideApiException.class, () -> fake.service.update(fake.user,
                5L, "a", body("{\"topicName\":\"B\"}"), false)).getField());
        assertEquals("topicCode", assertThrows(GuideApiException.class, () -> fake.service.update(fake.user,
                5L, "a", body("{\"expectedUpdatedAt\":\"2026-11-02T09:30:15Z\",\"topicCode\":\"b\"}"), false))
                .getField());
        assertEquals("spaceCode", assertThrows(GuideApiException.class, () -> fake.service.update(fake.user,
                5L, "a", body("{\"expectedUpdatedAt\":\"2026-11-02T09:30:15Z\",\"spaceCode\":\"x\"}"), false))
                .getField());
    }

    @Test
    void nullClearsAField() {
        FakeTopicApi fake = new FakeTopicApi();
        EsTopic topic = fake.addTopic(1, "a", "A", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.adminOfOpen = true;
        fake.service.update(fake.user, 5L, "a",
                body("{\"expectedUpdatedAt\":\"" + updatedAt(topic) + "\",\"topicSummary\":null}"), true);
        assertTrue(fake.lastFields.containsKey("topicSummary"));
        assertEquals(null, fake.lastFields.get("topicSummary"));
    }
}
