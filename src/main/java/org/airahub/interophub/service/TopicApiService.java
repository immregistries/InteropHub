package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.airahub.interophub.model.EsNeighborhood;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicStageDefinition;
import org.airahub.interophub.model.User;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The topic operations of {@code docs/tasks/topic-mcp-tools.md} (Sections 5 to 7), shared by the
 * HTTP API ({@code /api/topic-spaces}, {@code /api/topics}) and the MCP tools. Every method returns
 * the response body and reports failures as {@link GuideApiException}, so both callers give the same
 * answers. Scope checks stay with the callers; this class checks the user's rights.
 *
 * <p>Writes go through {@link TopicEditService} with source {@code API}, which validates the fields
 * and records each change in {@code es_topic_change} with the token used.
 */
public class TopicApiService {
    public static final String SOURCE = "API";

    /** Fields an agent may send on create (besides {@code topicCode} and {@code topicName}) and update. */
    public static final List<String> EDITABLE_FIELDS = List.of(
            "topicName", "topicSummary", "description", "searchKeywords", "topicEmoji", "neighborhoods",
            "stage", "path", "status", "policyStatus", "topicType", "confluenceUrl");

    private static final Pattern TOPIC_CODE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final int MAX_LIST = 500;

    private final Store store;
    private final Writer writer;

    public TopicApiService() {
        this(new HibernateTopicApiStore(), new EditServiceWriter(new TopicEditService()));
    }

    public TopicApiService(Store store, Writer writer) {
        this.store = store;
        this.writer = writer;
    }

    // ---------------------------------------------------------------- reads

    /** {@code GET /api/topic-spaces}, {@code list_topic_spaces}. */
    public JSONObject listSpaces(User user) {
        JSONArray rows = new JSONArray();
        for (EsTopicSpace space : store.spaces()) {
            if (space == null || space.getEsTopicSpaceId() == null
                    || !store.canViewSpace(user, space.getEsTopicSpaceId())) {
                continue;
            }
            rows.put(spaceSummary(user, space));
        }
        return new JSONObject().put("topicSpaces", rows);
    }

    /** {@code GET /api/topic-spaces/{spaceCode}}, {@code get_topic_space}. */
    public JSONObject space(User user, String spaceCode) {
        EsTopicSpace space = viewableSpace(user, spaceCode);
        long spaceId = space.getEsTopicSpaceId();
        JSONObject json = spaceSummary(user, space);
        json.put("description", nullable(space.getDescription()));
        json.put("stageConcept", nullable(space.getStageConceptDescription()));
        json.put("pathConcept", nullable(space.getPathConceptDescription()));

        JSONArray stages = new JSONArray();
        for (EsTopicStageDefinition stage : store.stages(spaceId)) {
            if (Boolean.FALSE.equals(stage.getIsActive())) {
                continue;
            }
            stages.put(new JSONObject().put("name", stage.getStageName())
                    .put("description", nullable(stage.getStageDescription())));
        }
        json.put("stages", stages);

        JSONArray paths = new JSONArray();
        for (EsTopicPathDefinition path : store.paths(spaceId)) {
            if (Boolean.FALSE.equals(path.getIsActive())) {
                continue;
            }
            paths.put(new JSONObject().put("name", path.getPathName())
                    .put("description", nullable(path.getPathDescription())));
        }
        json.put("paths", paths);

        JSONArray neighborhoods = new JSONArray();
        for (EsNeighborhood neighborhood : store.activeNeighborhoods(spaceId)) {
            neighborhoods.put(new JSONObject().put("name", neighborhood.getNeighborhoodName())
                    .put("description", nullable(neighborhood.getDescription())));
        }
        json.put("neighborhoods", neighborhoods);

        Set<String> topicTypes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> policyStatuses = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (EsTopic topic : store.topicsInSpace(spaceId)) {
            addIfPresent(topicTypes, topic.getTopicType());
            addIfPresent(policyStatuses, topic.getPolicyStatus());
        }
        json.put("topicTypesInUse", new JSONArray(topicTypes));
        json.put("policyStatusesInUse", new JSONArray(policyStatuses));
        json.put("statuses", new JSONArray(List.of("ACTIVE", "ARCHIVED", "RETIRED")));
        return json;
    }

    /** {@code GET /api/topic-spaces/{spaceCode}/topics}, {@code list_topics}. */
    public JSONObject listTopics(User user, String spaceCode, String status, String query, String updatedSince) {
        EsTopicSpace space = viewableSpace(user, spaceCode);
        Set<EsTopic.EsTopicStatus> statuses = statusFilter(status);
        Instant since = since(updatedSince);
        List<String> terms = terms(query);

        List<EsTopic> matches = new ArrayList<>();
        for (EsTopic topic : store.topicsInSpace(space.getEsTopicSpaceId())) {
            if (topic.getStatus() != null && !statuses.contains(topic.getStatus())) {
                continue;
            }
            if (since != null && !ApiTime.atOrAfter(topic.getUpdatedAt(), since.raw())) {
                continue;
            }
            if (!matchesAll(topic, terms)) {
                continue;
            }
            matches.add(topic);
        }
        matches.sort((a, b) -> {
            int byName = safe(a.getTopicName()).compareToIgnoreCase(safe(b.getTopicName()));
            return byName != 0 ? byName : Long.compare(a.getEsTopicId(), b.getEsTopicId());
        });
        boolean truncated = matches.size() > MAX_LIST;
        if (truncated) {
            matches = matches.subList(0, MAX_LIST);
        }
        Names names = names(space.getEsTopicSpaceId());
        Map<Long, List<String>> neighborhoods = store.neighborhoodNames(
                matches.stream().map(EsTopic::getEsTopicId).toList());
        JSONArray rows = new JSONArray();
        for (EsTopic topic : matches) {
            rows.put(topicRow(topic, space, names,
                    neighborhoods.getOrDefault(topic.getEsTopicId(), List.of())));
        }
        JSONObject json = new JSONObject();
        json.put("spaceCode", space.getSpaceCode());
        json.put("topics", rows);
        json.put("count", rows.length());
        json.put("truncated", truncated);
        return json;
    }

    /** {@code GET /api/topics/{topicCode or id}}, {@code get_topic}. */
    public JSONObject topic(User user, String topicRef) {
        EsTopic topic = viewableTopic(user, topicRef);
        return fullTopic(user, topic);
    }

    // ---------------------------------------------------------------- writes

    /** {@code POST /api/topic-spaces/{spaceCode}/topics}, {@code create_topic}. */
    public JSONObject create(User user, Long tokenId, String spaceCode, JSONObject body, boolean dryRun) {
        EsTopicSpace space = viewableSpace(user, spaceCode);
        if (body == null) {
            throw GuideApiException.invalidRequest("A JSON body is required.");
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        for (String key : body.keySet()) {
            if (!"topicCode".equals(key) && !EDITABLE_FIELDS.contains(key)) {
                throw GuideApiException.invalidField(key, unknownFieldMessage(key, true));
            }
            fields.put(key, fieldValue(body, key));
        }
        Object code = fields.get("topicCode");
        if (!(code instanceof String text) || text.isBlank()) {
            throw GuideApiException.invalidField("topicCode", "topicCode is required.");
        }
        String topicCode = text.trim();
        if (!TOPIC_CODE.matcher(topicCode).matches()) {
            throw GuideApiException.invalidField("topicCode", "topicCode may hold only letters, digits, hyphens,"
                    + " dots, and underscores, and must start with a letter or digit.");
        }
        fields.put("topicCode", topicCode);
        Object name = fields.get("topicName");
        if (!(name instanceof String nameText) || nameText.isBlank()) {
            throw GuideApiException.invalidField("topicName", "topicName is required.");
        }
        if (!store.canCreateTopic(user, space.getEsTopicSpaceId())) {
            if (!Boolean.TRUE.equals(space.getIsActive())) {
                throw GuideApiException.invalidState("Topic Space " + space.getSpaceCode()
                        + " is not active, so it cannot receive new topics.");
            }
            throw GuideApiException.forbidden("Only an admin of the Topic Space " + space.getSpaceCode()
                    + " can create topics in it. Ask a space admin, or use a space where list_topic_spaces"
                    + " shows canCreateTopics: true.");
        }
        Optional<EsTopic> existing = store.topicByCode(topicCode);
        if (existing.isPresent()) {
            throw GuideApiException.duplicate("topicCode", duplicateMessage(user, topicCode, existing.get()));
        }

        TopicEditService.TopicEditResult result = translate(
                () -> writer.create(user, space, fields, dryRun, tokenId), null);
        JSONObject json = new JSONObject();
        json.put("dryRun", dryRun);
        json.put("changes", changesJson(result.changes()));
        if (dryRun) {
            json.put("topic", pendingTopic(result, space));
        } else {
            EsTopic saved = store.topicById(result.topic().getEsTopicId()).orElse(result.topic());
            json.put("topic", fullTopic(user, saved));
        }
        return json;
    }

    /** {@code PATCH /api/topics/{topicCode or id}}, {@code update_topic}. */
    public JSONObject update(User user, Long tokenId, String topicRef, JSONObject body, boolean dryRun) {
        EsTopic topic = viewableTopic(user, topicRef);
        if (body == null) {
            throw GuideApiException.invalidRequest("A JSON body is required.");
        }
        String expected = null;
        Map<String, Object> fields = new LinkedHashMap<>();
        for (String key : body.keySet()) {
            if ("expectedUpdatedAt".equals(key)) {
                expected = body.isNull(key) ? null : body.opt(key) instanceof String s ? s : null;
                if (expected == null) {
                    throw GuideApiException.invalidField("expectedUpdatedAt",
                            "expectedUpdatedAt must be the updatedAt value from the last read of the topic.");
                }
                continue;
            }
            if (!EDITABLE_FIELDS.contains(key)) {
                throw GuideApiException.invalidField(key, unknownFieldMessage(key, false));
            }
            fields.put(key, fieldValue(body, key));
        }
        if (expected == null) {
            throw GuideApiException.invalidField("expectedUpdatedAt",
                    "expectedUpdatedAt is required: send the updatedAt value from your last read of the topic.");
        }
        try {
            ApiTime.parseInstant(expected);
        } catch (DateTimeParseException ex) {
            throw GuideApiException.invalidField("expectedUpdatedAt",
                    "expectedUpdatedAt must be an ISO-8601 UTC timestamp, as returned in updatedAt.");
        }
        if (fields.isEmpty()) {
            throw GuideApiException.invalidRequest("Send at least one field to change.");
        }
        if (!store.canEditTopic(user, topic)) {
            throw GuideApiException.notEditor(topic.getTopicName());
        }
        if (!ApiTime.sameInstant(topic.getUpdatedAt(), expected)) {
            throw conflict(user, topic);
        }
        // The service compares at full database precision; hand it the value just read.
        LocalDateTime expectedAt = topic.getUpdatedAt();

        TopicEditService.TopicEditResult preview = translate(
                () -> writer.update(user, topic, expectedAt, fields, true, tokenId), topic);
        TopicEditService.TopicEditResult result = preview;
        if (!dryRun && !preview.changes().isEmpty()) {
            result = translate(() -> writer.update(user, topic, expectedAt, fields, false, tokenId), topic);
        }
        JSONObject json = new JSONObject();
        json.put("dryRun", dryRun);
        json.put("changes", changesJson(result.changes()));
        if (dryRun) {
            json.put("topic", pendingTopic(result, spaceOf(topic)));
        } else {
            EsTopic saved = store.topicById(topic.getEsTopicId()).orElse(result.topic());
            json.put("topic", fullTopic(user, saved));
        }
        return json;
    }

    // ---------------------------------------------------------------- lookups

    private EsTopicSpace viewableSpace(User user, String spaceCode) {
        String code = spaceCode == null ? "" : spaceCode.trim();
        EsTopicSpace space = code.isEmpty() ? null : store.spaceByCode(code).orElse(null);
        if (space == null || !store.canViewSpace(user, space.getEsTopicSpaceId())) {
            throw GuideApiException.notFound("No Topic Space with code '" + code
                    + "' that you can see. list_topic_spaces lists the ones you can.");
        }
        return space;
    }

    private EsTopic viewableTopic(User user, String topicRef) {
        String ref = topicRef == null ? "" : topicRef.trim();
        Optional<EsTopic> topic = Optional.empty();
        if (!ref.isEmpty()) {
            topic = store.topicByCode(ref);
            if (topic.isEmpty() && ref.chars().allMatch(Character::isDigit) && ref.length() < 18) {
                topic = store.topicById(Long.parseLong(ref));
            }
        }
        if (topic.isEmpty() || !store.canViewSpace(user, topic.get().getEsTopicSpaceId())) {
            throw GuideApiException.notFound("No topic with code or ID '" + ref + "' that you can see.");
        }
        return topic.get();
    }

    private EsTopicSpace spaceOf(EsTopic topic) {
        return store.spaceById(topic.getEsTopicSpaceId())
                .orElseThrow(() -> GuideApiException.notFound("That topic's Topic Space was not found."));
    }

    // ---------------------------------------------------------------- JSON

    private JSONObject spaceSummary(User user, EsTopicSpace space) {
        long spaceId = space.getEsTopicSpaceId();
        JSONObject json = new JSONObject();
        json.put("spaceCode", space.getSpaceCode());
        json.put("spaceName", space.getSpaceName());
        json.put("visibility", space.getVisibility() == null ? JSONObject.NULL : space.getVisibility().name());
        json.put("active", Boolean.TRUE.equals(space.getIsActive()));
        json.put("topicCount", store.topicsInSpace(spaceId).stream()
                .filter(t -> t.getStatus() == EsTopic.EsTopicStatus.ACTIVE).count());
        json.put("canCreateTopics", store.canCreateTopic(user, spaceId));
        json.put("url", store.spaceUrl(space));
        return json;
    }

    private JSONObject topicRow(EsTopic topic, EsTopicSpace space, Names names, List<String> neighborhoods) {
        JSONObject json = new JSONObject();
        json.put("topicId", topic.getEsTopicId());
        json.put("topicCode", topic.getTopicCode());
        json.put("spaceCode", space.getSpaceCode());
        json.put("topicName", topic.getTopicName());
        json.put("topicSummary", nullable(topic.getTopicSummary()));
        json.put("topicEmoji", nullable(topic.getTopicEmoji()));
        json.put("stage", nullable(names.stage(topic.getEsTopicStageDefinitionId())));
        json.put("path", nullable(names.path(topic.getEsTopicPathDefinitionId())));
        json.put("neighborhoods", new JSONArray(neighborhoods));
        json.put("status", topic.getStatus() == null ? JSONObject.NULL : topic.getStatus().name());
        json.put("updatedAt", nullable(ApiTime.format(topic.getUpdatedAt())));
        json.put("url", topic.getEsTopicId() == null ? JSONObject.NULL : store.topicUrl(topic.getEsTopicId()));
        return json;
    }

    private JSONObject fullTopic(User user, EsTopic topic) {
        EsTopicSpace space = spaceOf(topic);
        Names names = names(space.getEsTopicSpaceId());
        List<String> neighborhoods = store.neighborhoodNames(List.of(topic.getEsTopicId()))
                .getOrDefault(topic.getEsTopicId(), List.of());
        JSONObject json = topicRow(topic, space, names, neighborhoods);
        addDetailFields(json, topic);
        json.put("createdAt", nullable(ApiTime.format(topic.getCreatedAt())));
        json.put("canEdit", store.canEditTopic(user, topic));

        JSONArray editors = new JSONArray();
        for (Editor editor : store.editors(topic.getEsTopicId())) {
            editors.put(new JSONObject().put("displayName", editor.displayName()).put("role", editor.role()));
        }
        json.put("editors", editors);

        JSONArray relationships = new JSONArray();
        for (Relationship relationship : store.relationships(topic.getEsTopicId())) {
            EsTopic other = store.topicById(relationship.otherTopicId()).orElse(null);
            if (other == null || !store.canViewSpace(user, other.getEsTopicSpaceId())) {
                continue;
            }
            JSONObject row = new JSONObject();
            row.put("relationshipType", relationship.type());
            row.put("direction", relationship.outgoing() ? "outgoing" : "incoming");
            row.put("label", relationship.label());
            row.put("topicId", other.getEsTopicId());
            row.put("topicCode", other.getTopicCode());
            row.put("topicName", other.getTopicName());
            row.put("url", store.topicUrl(other.getEsTopicId()));
            relationships.put(row);
        }
        json.put("relationships", relationships);

        JSONArray references = new JSONArray();
        for (GuideReference guide : store.guides(topic.getEsTopicId())) {
            JSONObject row = new JSONObject();
            row.put("documentKey", guide.documentKey());
            row.put("title", nullable(guide.title()));
            row.put("repositoryUrl", nullable(guide.repositoryUrl()));
            row.put("hosting", guide.hosting());
            row.put("active", guide.active());
            JSONArray urls = new JSONArray();
            for (String[] url : guide.urls()) {
                urls.put(new JSONObject().put("url", url[0]).put("label", nullable(url[1])));
            }
            row.put("urls", urls);
            references.put(row);
        }
        json.put("topicReferences", references);
        return json;
    }

    /** The topic as a dry run would save it, built from the service's result. */
    private JSONObject pendingTopic(TopicEditService.TopicEditResult result, EsTopicSpace space) {
        EsTopic topic = result.topic();
        Names names = names(space.getEsTopicSpaceId());
        List<String> neighborhoods;
        Object change = result.changes().get("neighborhoods");
        if (change instanceof Map<?, ?> diff && diff.get("new") instanceof List<?> list) {
            neighborhoods = list.stream().map(String::valueOf).toList();
        } else if (topic.getEsTopicId() != null) {
            neighborhoods = store.neighborhoodNames(List.of(topic.getEsTopicId()))
                    .getOrDefault(topic.getEsTopicId(), List.of());
        } else {
            neighborhoods = List.of();
        }
        JSONObject json = topicRow(topic, space, names, neighborhoods);
        addDetailFields(json, topic);
        return json;
    }

    private static void addDetailFields(JSONObject json, EsTopic topic) {
        json.put("description", nullable(topic.getDescription()));
        json.put("searchKeywords", nullable(topic.getSearchKeywords()));
        json.put("policyStatus", nullable(topic.getPolicyStatus()));
        json.put("topicType", nullable(topic.getTopicType()));
        json.put("confluenceUrl", nullable(topic.getConfluenceUrl()));
    }

    private static JSONObject changesJson(Map<String, Object> changes) {
        JSONObject json = new JSONObject();
        for (Map.Entry<String, Object> entry : changes.entrySet()) {
            if (!"topicCode".equals(entry.getKey()) && !EDITABLE_FIELDS.contains(entry.getKey())) {
                continue; // priorities and the space id are not part of the API
            }
            if (entry.getValue() instanceof Map<?, ?> diff) {
                if (isEmpty(diff.get("old")) && isEmpty(diff.get("new"))) {
                    continue; // a create lists every field; leave out the ones it does not set
                }
                json.put(entry.getKey(), new JSONObject()
                        .put("old", jsonValue(diff.get("old")))
                        .put("new", jsonValue(diff.get("new"))));
            }
        }
        return json;
    }

    private static boolean isEmpty(Object value) {
        return value == null || value == JSONObject.NULL || (value instanceof List<?> list && list.isEmpty());
    }

    private static Object jsonValue(Object value) {
        if (value == null) {
            return JSONObject.NULL;
        }
        if (value instanceof List<?> list) {
            return new JSONArray(list);
        }
        return value;
    }

    private GuideApiException conflict(User user, EsTopic current) {
        return GuideApiException.conflict("The topic changed after you read it (updatedAt is now "
                + ApiTime.format(current.getUpdatedAt()) + "). Show the user what changed in 'current', then"
                + " retry with the new updatedAt.", fullTopic(user, current).toString());
    }

    private String duplicateMessage(User user, String topicCode, EsTopic existing) {
        if (store.canViewSpace(user, existing.getEsTopicSpaceId())) {
            return "Topic code '" + topicCode + "' is already used by topic " + existing.getEsTopicId()
                    + " (\"" + existing.getTopicName() + "\"). Topic codes are unique across all Topic Spaces.";
        }
        return "Topic code '" + topicCode + "' is already in use. Topic codes are unique across all Topic Spaces.";
    }

    private static String unknownFieldMessage(String key, boolean creating) {
        if ("topicCode".equals(key)) {
            return "A topic's code cannot be changed.";
        }
        if ("spaceCode".equals(key) || "topicSpaceId".equals(key)) {
            return creating ? "The Topic Space comes from the URL, not the body."
                    : "A topic cannot be moved to another Topic Space through the API.";
        }
        return "Field '" + key + "' is not accepted. Accepted fields: "
                + (creating ? "topicCode, " : "expectedUpdatedAt, ") + String.join(", ", EDITABLE_FIELDS) + ".";
    }

    /** JSON value to what {@link TopicEditService} expects: text, null, or a list of names. */
    private static Object fieldValue(JSONObject body, String key) {
        if (body.isNull(key)) {
            return null;
        }
        Object value = body.get(key);
        if ("neighborhoods".equals(key)) {
            if (!(value instanceof JSONArray array)) {
                throw GuideApiException.invalidField(key, "neighborhoods must be a list of neighborhood names.");
            }
            List<String> names = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                if (!(array.get(i) instanceof String name)) {
                    throw GuideApiException.invalidField(key, "neighborhoods must be a list of neighborhood names.");
                }
                names.add(name);
            }
            return names;
        }
        if (!(value instanceof String)) {
            throw GuideApiException.invalidField(key, "Field '" + key + "' must be text or null.");
        }
        return value;
    }

    private TopicEditService.TopicEditResult translate(EditCall call, EsTopic topic) {
        try {
            return call.run();
        } catch (TopicEditService.TopicConflictException ex) {
            throw GuideApiException.conflict(ex.getMessage(), null);
        } catch (TopicEditService.ValidationException ex) {
            String field = ex.getField();
            if ("topicCode".equals(field) && ex.getMessage() != null && ex.getMessage().contains("already in use")) {
                throw GuideApiException.duplicate(field, ex.getMessage());
            }
            if ("space".equals(field)) {
                throw GuideApiException.invalidState(ex.getMessage());
            }
            throw GuideApiException.invalidField(field, ex.getMessage());
        } catch (SecurityException ex) {
            if (topic != null) {
                throw GuideApiException.notEditor(topic.getTopicName());
            }
            throw GuideApiException.forbidden(ex.getMessage());
        }
    }

    // ---------------------------------------------------------------- filters

    private static Set<EsTopic.EsTopicStatus> statusFilter(String status) {
        String value = status == null ? "" : status.trim();
        if (value.isEmpty()) {
            return Set.of(EsTopic.EsTopicStatus.ACTIVE);
        }
        Set<EsTopic.EsTopicStatus> result = new LinkedHashSet<>();
        for (String part : value.split(",")) {
            String name = part.trim().toUpperCase(Locale.ROOT);
            if (name.isEmpty()) {
                continue;
            }
            if ("ALL".equals(name)) {
                return Set.of(EsTopic.EsTopicStatus.values());
            }
            try {
                result.add(EsTopic.EsTopicStatus.valueOf(name));
            } catch (IllegalArgumentException ex) {
                throw GuideApiException.invalidField("status",
                        "status must be ACTIVE, ARCHIVED, RETIRED, ALL, or a comma-separated list of them.");
            }
        }
        return result.isEmpty() ? Set.of(EsTopic.EsTopicStatus.ACTIVE) : result;
    }

    private static Instant since(String updatedSince) {
        if (updatedSince == null || updatedSince.isBlank()) {
            return null;
        }
        try {
            ApiTime.parseInstant(updatedSince);
            return new Instant(updatedSince.trim());
        } catch (DateTimeParseException ex) {
            throw GuideApiException.invalidField("updatedSince",
                    "updatedSince must be an ISO-8601 UTC timestamp such as 2026-11-24T00:00:00Z.");
        }
    }

    static List<String> terms(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        List<String> terms = new ArrayList<>();
        for (String part : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!part.isEmpty()) {
                terms.add(part);
            }
        }
        return terms;
    }

    /** Every term must appear in the topic's code, name, summary, or search keywords. */
    static boolean matchesAll(EsTopic topic, List<String> terms) {
        if (terms.isEmpty()) {
            return true;
        }
        String haystack = (safe(topic.getTopicCode()) + " " + safe(topic.getTopicName()) + " "
                + safe(topic.getTopicSummary()) + " " + safe(topic.getSearchKeywords())).toLowerCase(Locale.ROOT);
        for (String term : terms) {
            if (!haystack.contains(term)) {
                return false;
            }
        }
        return true;
    }

    private Names names(long spaceId) {
        Map<Long, String> stages = new LinkedHashMap<>();
        for (EsTopicStageDefinition stage : store.stages(spaceId)) {
            stages.put(stage.getEsTopicStageDefinitionId(), stage.getStageName());
        }
        Map<Long, String> paths = new LinkedHashMap<>();
        for (EsTopicPathDefinition path : store.paths(spaceId)) {
            paths.put(path.getEsTopicPathDefinitionId(), path.getPathName());
        }
        return new Names(stages, paths);
    }

    private static void addIfPresent(Set<String> values, String value) {
        if (value != null && !value.isBlank()) {
            values.add(value.trim());
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static Object nullable(Object value) {
        return value == null ? JSONObject.NULL : value;
    }

    private record Names(Map<Long, String> stages, Map<Long, String> paths) {
        String stage(Long id) {
            return id == null ? null : stages.get(id);
        }

        String path(Long id) {
            return id == null ? null : paths.get(id);
        }
    }

    private record Instant(String raw) {
    }

    @FunctionalInterface
    private interface EditCall {
        TopicEditService.TopicEditResult run();
    }

    // ---------------------------------------------------------------- seams

    public record Editor(String displayName, String role) {
    }

    /** One link, seen from the topic being read. {@code label} reads "this topic {label} other topic". */
    public record Relationship(String type, boolean outgoing, String label, long otherTopicId) {
    }

    /** {@code urls} holds {url, label} pairs. */
    public record GuideReference(String documentKey, String title, String repositoryUrl, String hosting,
            boolean active, List<String[]> urls) {
    }

    /** Data access, so the service can be tested without a database. */
    public interface Store {
        List<EsTopicSpace> spaces();

        Optional<EsTopicSpace> spaceByCode(String spaceCode);

        Optional<EsTopicSpace> spaceById(Long spaceId);

        boolean canViewSpace(User user, Long spaceId);

        boolean canCreateTopic(User user, Long spaceId);

        boolean canEditTopic(User user, EsTopic topic);

        List<EsTopicStageDefinition> stages(long spaceId);

        List<EsTopicPathDefinition> paths(long spaceId);

        List<EsNeighborhood> activeNeighborhoods(long spaceId);

        /** Every topic in the space, whatever its status. */
        List<EsTopic> topicsInSpace(long spaceId);

        Optional<EsTopic> topicByCode(String topicCode);

        Optional<EsTopic> topicById(long topicId);

        Map<Long, List<String>> neighborhoodNames(List<Long> topicIds);

        List<Editor> editors(long topicId);

        List<Relationship> relationships(long topicId);

        List<GuideReference> guides(long topicId);

        String topicUrl(long topicId);

        String spaceUrl(EsTopicSpace space);
    }

    /** The write path; production uses {@link TopicEditService} with source {@code API}. */
    public interface Writer {
        TopicEditService.TopicEditResult create(User user, EsTopicSpace space, Map<String, ?> fields,
                boolean dryRun, Long tokenId);

        TopicEditService.TopicEditResult update(User user, EsTopic topic, LocalDateTime expectedUpdatedAt,
                Map<String, ?> fields, boolean dryRun, Long tokenId);
    }

    static final class EditServiceWriter implements Writer {
        private final TopicEditService service;

        EditServiceWriter(TopicEditService service) {
            this.service = service;
        }

        @Override
        public TopicEditService.TopicEditResult create(User user, EsTopicSpace space, Map<String, ?> fields,
                boolean dryRun, Long tokenId) {
            return service.create(user, space, fields, SOURCE, dryRun, tokenId);
        }

        @Override
        public TopicEditService.TopicEditResult update(User user, EsTopic topic, LocalDateTime expectedUpdatedAt,
                Map<String, ?> fields, boolean dryRun, Long tokenId) {
            return service.update(user, topic, expectedUpdatedAt, fields, SOURCE, dryRun, tokenId);
        }
    }
}
