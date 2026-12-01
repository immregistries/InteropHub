package org.airahub.interophub.mcp;

import java.util.List;
import org.airahub.interophub.mcp.McpProtocolHandler.Caller;
import org.airahub.interophub.mcp.McpProtocolHandler.McpTool;
import org.airahub.interophub.service.GuideApiException;
import org.airahub.interophub.service.GuideScopes;
import org.airahub.interophub.service.TopicApiService;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The six topic tools of {@code docs/tasks/topic-mcp-tools.md}, Section 6. Each one calls the same
 * {@link TopicApiService} method as its HTTP endpoint.
 */
public final class TopicTools {

    static final String FIELDS_HELP = "Fields: topicName, topicSummary (max 300 characters), description,"
            + " searchKeywords, topicEmoji, neighborhoods (list of names; replaces the whole set), stage, path,"
            + " status (ACTIVE, ARCHIVED, RETIRED), policyStatus, topicType, confluenceUrl. Use only the stage,"
            + " path, and neighborhood names get_topic_space returns. A field you leave out is unchanged;"
            + " a field sent as null is cleared (topicName and status cannot be cleared).";

    private TopicTools() {
    }

    public static List<McpTool> all(TopicApiService service) {
        return List.of(
                new Tool("list_topic_spaces",
                        "List the Topic Spaces you can see in InteropHub: spaceCode, name, visibility, whether"
                                + " active, number of active topics, and canCreateTopics (whether you may create"
                                + " topics there).",
                        schema(new JSONObject(), List.of()), GuideScopes.TOPICS_READ, true,
                        (caller, args) -> service.listSpaces(caller.user())),
                new Tool("get_topic_space",
                        "Read one Topic Space: its description, the stage and path names with their"
                                + " descriptions (and what stages and paths mean in this space), the active"
                                + " neighborhood names, and the topicType and policyStatus values already in use."
                                + " Call this before creating or editing a topic, and use only the stage, path,"
                                + " and neighborhood names it returns.",
                        schema(new JSONObject().put("space", text("The spaceCode, for example"
                                + " aira-opportunity-nursery."))), GuideScopes.TOPICS_READ, true,
                        (caller, args) -> service.space(caller.user(), required(args, "space"))),
                new Tool("list_topics",
                        "List the topics in a Topic Space: topicId, topicCode, name, summary, emoji, stage,"
                                + " path, neighborhoods, status, updatedAt, url. Defaults to ACTIVE topics."
                                + " Before creating a topic, search here with query and report likely duplicates"
                                + " to the user instead of creating another topic.",
                        schema(new JSONObject()
                                .put("space", text("The spaceCode."))
                                .put("status", text("ACTIVE (default), ARCHIVED, RETIRED, ALL, or a"
                                        + " comma-separated list."))
                                .put("query", text("Words to find; every word must appear in the topic's code,"
                                        + " name, summary, or search keywords."))
                                .put("updated_since", text("ISO-8601 UTC timestamp; only topics updated at or"
                                        + " after it.")),
                                List.of("space")), GuideScopes.TOPICS_READ, true,
                        (caller, args) -> service.listTopics(caller.user(), required(args, "space"),
                                optional(args, "status"), optional(args, "query"), optional(args, "updated_since"))),
                new Tool("get_topic",
                        "Read one topic with every field, including updatedAt (needed to update it), canEdit,"
                                + " editors (champions and support subscribers, by name), relationships to other"
                                + " topics (read-only), and topicReferences (registered Topic Reference guides).",
                        schema(new JSONObject().put("topic", text("The topicCode, or the numeric topicId."))),
                        GuideScopes.TOPICS_READ, true,
                        (caller, args) -> service.topic(caller.user(), required(args, "topic"))),
                new Tool("update_topic",
                        "Change some of a topic's basic information. Send expected_updated_at, the updatedAt"
                                + " from your last get_topic; if someone changed the topic since, the update is"
                                + " refused with error 'conflict' and the current values: show the user what"
                                + " changed, re-read, and try again only with their agreement. Run with dry_run"
                                + " true first and show the user the changes before changing a topic's name,"
                                + " status, or stage. Returns the topic as saved and the field-by-field changes. "
                                + FIELDS_HELP,
                        schema(new JSONObject()
                                .put("topic", text("The topicCode, or the numeric topicId."))
                                .put("expected_updated_at", text("updatedAt from your last read of the topic."))
                                .put("fields", new JSONObject().put("type", "object")
                                        .put("description", "The fields to change. " + FIELDS_HELP))
                                .put("dry_run", new JSONObject().put("type", "boolean")
                                        .put("description", "Check everything and show the changes without"
                                                + " saving.")),
                                List.of("topic", "expected_updated_at", "fields")), GuideScopes.TOPICS_WRITE, false,
                        (caller, args) -> {
                            JSONObject body = fields(args);
                            body.put("expectedUpdatedAt", required(args, "expected_updated_at"));
                            return service.update(caller.user(), caller.tokenId(), required(args, "topic"), body,
                                    args.optBoolean("dry_run", false));
                        }),
                new Tool("create_topic",
                        "Create a topic in a Topic Space where list_topic_spaces shows canCreateTopics true."
                                + " First call get_topic_space, and search with list_topics for duplicates."
                                + " Propose a topic_code in the style of the space's existing codes and confirm"
                                + " it with the user. Run with dry_run true, show the user the result, and create"
                                + " only after they agree. Returns the topic with its topicId. " + FIELDS_HELP,
                        schema(new JSONObject()
                                .put("space", text("The spaceCode."))
                                .put("topic_code", text("Unique across all spaces: letters, digits, hyphens,"
                                        + " dots, underscores; at most 80 characters."))
                                .put("topic_name", text("The topic's name."))
                                .put("fields", new JSONObject().put("type", "object")
                                        .put("description", "Other fields to set. " + FIELDS_HELP))
                                .put("dry_run", new JSONObject().put("type", "boolean")
                                        .put("description", "Check everything and show what would be saved"
                                                + " without saving.")),
                                List.of("space", "topic_code", "topic_name")), GuideScopes.TOPICS_WRITE, false,
                        (caller, args) -> {
                            JSONObject body = fields(args);
                            if (body.has("topicCode") || body.has("topicName")) {
                                throw GuideApiException.invalidRequest(
                                        "Pass topic_code and topic_name as arguments, not inside fields.");
                            }
                            body.put("topicCode", required(args, "topic_code"));
                            body.put("topicName", required(args, "topic_name"));
                            return service.create(caller.user(), caller.tokenId(), required(args, "space"), body,
                                    args.optBoolean("dry_run", false));
                        }));
    }

    private static JSONObject fields(JSONObject args) {
        if (!args.has("fields") || args.isNull("fields")) {
            return new JSONObject();
        }
        Object raw = args.get("fields");
        if (!(raw instanceof JSONObject object)) {
            throw GuideApiException.invalidField("fields", "fields must be an object of topic fields.");
        }
        // A copy, so the caller can add keys; JSON nulls stay explicit (they clear a field).
        JSONObject copy = new JSONObject();
        for (String key : object.keySet()) {
            copy.put(key, object.get(key));
        }
        return copy;
    }

    private static String required(JSONObject args, String name) {
        String value = optional(args, name);
        if (value == null || value.isBlank()) {
            throw GuideApiException.invalidField(name, name + " is required.");
        }
        return value;
    }

    private static String optional(JSONObject args, String name) {
        if (!args.has(name) || args.isNull(name)) {
            return null;
        }
        Object value = args.get(name);
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Number number) {
            return number.toString();
        }
        throw GuideApiException.invalidField(name, name + " must be text.");
    }

    private static JSONObject text(String description) {
        return new JSONObject().put("type", "string").put("description", description);
    }

    private static JSONObject schema(JSONObject properties) {
        return schema(properties, List.copyOf(properties.keySet()));
    }

    private static JSONObject schema(JSONObject properties, List<String> required) {
        JSONObject schema = new JSONObject();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", new JSONArray(required));
        }
        schema.put("additionalProperties", false);
        return schema;
    }

    @FunctionalInterface
    interface Call {
        JSONObject run(Caller caller, JSONObject arguments);
    }

    record Tool(String name, String description, JSONObject inputSchema, String requiredScope, boolean readOnly,
            Call body) implements McpTool {
        @Override
        public JSONObject call(Caller caller, JSONObject arguments) {
            return body.run(caller, arguments);
        }
    }
}
