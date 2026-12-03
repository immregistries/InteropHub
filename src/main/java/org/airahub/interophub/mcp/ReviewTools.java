package org.airahub.interophub.mcp;

import java.util.List;
import org.airahub.interophub.mcp.McpProtocolHandler.McpTool;
import org.airahub.interophub.service.GuideApiException;
import org.airahub.interophub.service.GuideReviewService;
import org.airahub.interophub.service.GuideScopes;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Review round and review question tools (contract 8.2). Each calls the same
 * {@link GuideReviewService} method as its HTTP endpoint and returns the same JSON.
 * Answering is not a tool: answers are a reviewer's own act in the guide.
 */
public final class ReviewTools {

    static final String READ = GuideScopes.COMMENTS + "|" + GuideScopes.TOPICS_READ;

    private static final String QUESTION_HELP = "type is yes_no, choose_one, choose_any, short_text, or long_text."
            + " options (2 to 12 texts) only for choose_one and choose_any; allow_other adds an Other option to those."
            + " anchor is a section anchor of the guide, or _document for the whole guide (then no block_index or"
            + " snippet). Question text is one sentence, at most 300 characters.";

    private ReviewTools() {
    }

    public static List<McpTool> all(GuideReviewService service) {
        return List.of(
                new TopicTools.Tool("list_review_rounds",
                        "List a Topic Reference guide's review rounds, newest first, with each round's label, dates,"
                                + " focus, round author, counts, and roster: every reviewer's status (INVITED,"
                                + " NOT_STARTED, STARTED, COMPLETE, NOT_THIS_ROUND), comment count, overall review"
                                + " (summaryCommentId), and required questions answered. For the topic team only.",
                        schema(new JSONObject().put("document", text("The guide's documentKey.")), List.of("document")),
                        READ, true,
                        (caller, args) -> service.rounds(caller.user(), required(args, "document"))),
                new TopicTools.Tool("list_review_questions",
                        "List a review round's questions with their place in the guide, type, options, required"
                                + " flag, state, tally, and answers (with names) where you may see them. Without"
                                + " round_id: the active round, else the newest round. Use it to summarize what"
                                + " reviewers said.",
                        schema(new JSONObject()
                                .put("document", text("The guide's documentKey."))
                                .put("round_id", integer("The review round's roundId (optional).")),
                                List.of("document")), READ, true,
                        (caller, args) -> {
                            String document = required(args, "document");
                            long roundId = args.has("round_id") && !args.isNull("round_id")
                                    ? id(args, "round_id")
                                    : service.defaultRoundId(caller.user(), document);
                            return service.questions(caller.user(), document, roundId);
                        }),
                new TopicTools.Tool("create_review_question",
                        "Ask the reviewers of a review round a question, placed in the guide like a comment. A"
                                + " required question must be answered before a review is complete; adding one to an"
                                + " open round reopens Complete reviews (listed in reopenedReviewers). Run with"
                                + " dry_run true first and show the user the question. " + QUESTION_HELP,
                        schema(new JSONObject()
                                .put("document", text("The guide's documentKey."))
                                .put("round_id", integer("The review round's roundId."))
                                .put("anchor", text("Section anchor, or _document."))
                                .put("text", text("The question, one sentence."))
                                .put("type", text("yes_no, choose_one, choose_any, short_text, or long_text."))
                                .put("required", bool("Whether a review needs this answered to be complete."))
                                .put("options", new JSONObject().put("type", "array")
                                        .put("items", new JSONObject().put("type", "string"))
                                        .put("description", "Option texts, for choose_one and choose_any."))
                                .put("allow_other", bool("Add an Other option with a text box (choice types)."))
                                .put("block_index", integer("Block within the anchor area (optional)."))
                                .put("snippet", text("The block's first 120 characters (optional)."))
                                .put("dry_run", bool("Check everything without saving.")),
                                List.of("document", "round_id", "anchor", "text", "type", "required")),
                        GuideScopes.TOPICS_WRITE, false,
                        (caller, args) -> {
                            JSONObject body = new JSONObject();
                            body.put("anchor", required(args, "anchor"));
                            body.put("text", required(args, "text"));
                            body.put("type", required(args, "type"));
                            body.put("required", args.opt("required"));
                            copy(args, body, "options", "options");
                            copy(args, body, "allow_other", "allowOther");
                            copy(args, body, "block_index", "blockIndex");
                            copy(args, body, "snippet", "snippet");
                            return service.createQuestion(caller.user(), caller.tokenId(), required(args, "document"),
                                    id(args, "round_id"), body, args.optBoolean("dry_run", false)).body();
                        }),
                new TopicTools.Tool("update_review_question",
                        "Change a review question: re-place it (anchor, block_index, snippet), change required, or"
                                + " set state to WITHDRAWN (final) or OPEN (reopen a resolved question). text, type,"
                                + " options, and allow_other change only until someone answers; after that, withdraw"
                                + " it and ask a new one. Send expected_updated_at from your last read. Run with"
                                + " dry_run true first. " + QUESTION_HELP,
                        schema(new JSONObject()
                                .put("document", text("The guide's documentKey."))
                                .put("question_id", integer("The question's questionId."))
                                .put("anchor", text("Section anchor, or _document."))
                                .put("block_index", integer("Block within the anchor area."))
                                .put("snippet", text("The block's first 120 characters."))
                                .put("text", text("The question, one sentence."))
                                .put("type", text("yes_no, choose_one, choose_any, short_text, or long_text."))
                                .put("options", new JSONObject().put("type", "array")
                                        .put("items", new JSONObject().put("type", "string"))
                                        .put("description", "Option texts; replaces the list."))
                                .put("allow_other", bool("Add an Other option (choice types)."))
                                .put("required", bool("Whether a review needs this answered."))
                                .put("state", text("WITHDRAWN or OPEN. To resolve, use resolve_review_question."))
                                .put("expected_updated_at", text("updatedAt from your last read of the question."))
                                .put("dry_run", bool("Check everything without saving.")),
                                List.of("document", "question_id")),
                        GuideScopes.TOPICS_WRITE, false,
                        (caller, args) -> {
                            String document = required(args, "document");
                            long questionId = id(args, "question_id");
                            JSONObject body = new JSONObject();
                            copy(args, body, "anchor", "anchor");
                            copy(args, body, "block_index", "blockIndex");
                            copy(args, body, "snippet", "snippet");
                            copy(args, body, "text", "text");
                            copy(args, body, "type", "type");
                            copy(args, body, "options", "options");
                            copy(args, body, "allow_other", "allowOther");
                            copy(args, body, "required", "required");
                            copy(args, body, "state", "state");
                            copy(args, body, "expected_updated_at", "expectedUpdatedAt");
                            long roundId = service.questionRoundId(caller.user(), document, questionId);
                            return service.patchQuestion(caller.user(), caller.tokenId(), document, roundId,
                                    questionId, body, args.optBoolean("dry_run", false));
                        }),
                new TopicTools.Tool("resolve_review_question",
                        "Close a review question with a short resolution note, for example \"Decided: option B.\""
                                + " Its answers and tally are kept and it takes no more answers; it can be reopened"
                                + " with update_review_question. Allowed after the round is over, so the outcome can"
                                + " be recorded late. Calling it on a resolved question replaces the note.",
                        schema(new JSONObject()
                                .put("document", text("The guide's documentKey."))
                                .put("question_id", integer("The question's questionId."))
                                .put("resolution_note", text("What was decided, 1 to 500 characters.")),
                                List.of("document", "question_id", "resolution_note")),
                        GuideScopes.TOPICS_WRITE, false,
                        (caller, args) -> {
                            String document = required(args, "document");
                            long questionId = id(args, "question_id");
                            long roundId = service.questionRoundId(caller.user(), document, questionId);
                            JSONObject current = findQuestion(service.questions(caller.user(), document, roundId),
                                    questionId);
                            JSONObject body = new JSONObject();
                            if (!"RESOLVED".equals(current.optString("state"))) {
                                body.put("state", "RESOLVED");
                            }
                            body.put("resolutionNote", required(args, "resolution_note"));
                            return service.patchQuestion(caller.user(), caller.tokenId(), document, roundId,
                                    questionId, body, false);
                        }));
    }

    private static JSONObject findQuestion(JSONObject listing, long questionId) {
        JSONArray questions = listing.getJSONArray("questions");
        for (int i = 0; i < questions.length(); i++) {
            JSONObject question = questions.getJSONObject(i);
            if (question.optLong("questionId") == questionId) {
                return question;
            }
        }
        throw GuideApiException.notFound("That question was not found.");
    }

    private static void copy(JSONObject args, JSONObject body, String from, String to) {
        if (args.has(from)) {
            body.put(to, args.get(from));
        }
    }

    private static long id(JSONObject args, String name) {
        Object raw = args.opt(name);
        if (raw instanceof Number number && number.doubleValue() == number.longValue() && number.longValue() > 0) {
            return number.longValue();
        }
        if (raw instanceof String text && text.matches("[1-9][0-9]{0,18}")) {
            return Long.parseLong(text);
        }
        throw GuideApiException.invalidField(name, name + " must be a positive whole number.");
    }

    private static String required(JSONObject args, String name) {
        Object raw = args.opt(name);
        if (raw instanceof String text && !text.isBlank()) {
            return text;
        }
        throw GuideApiException.invalidField(name, name + " is required.");
    }

    private static JSONObject text(String description) {
        return new JSONObject().put("type", "string").put("description", description);
    }

    private static JSONObject integer(String description) {
        return new JSONObject().put("type", "integer").put("description", description);
    }

    private static JSONObject bool(String description) {
        return new JSONObject().put("type", "boolean").put("description", description);
    }

    private static JSONObject schema(JSONObject properties, List<String> required) {
        JSONObject schema = new JSONObject();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", new JSONArray(required));
        schema.put("additionalProperties", false);
        return schema;
    }
}
