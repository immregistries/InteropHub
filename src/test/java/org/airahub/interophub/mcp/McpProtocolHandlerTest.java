package org.airahub.interophub.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.service.ApiTime;
import org.airahub.interophub.service.FakeTopicApi;
import org.airahub.interophub.service.GuideScopes;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class McpProtocolHandlerTest {

    private final FakeTopicApi fake = new FakeTopicApi();
    private final McpProtocolHandler handler = new McpProtocolHandler(TopicTools.all(fake.service), "test", "Hi.");

    private McpProtocolHandler.Caller caller(String... scopes) {
        return new McpProtocolHandler.Caller(fake.user, 77L, Set.of(scopes));
    }

    private String open(McpProtocolHandler.Caller caller) {
        McpProtocolHandler.McpHttpResult result = handler.handle(caller, "POST", null, null,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}");
        assertEquals(200, result.status());
        JSONObject body = new JSONObject(result.body()).getJSONObject("result");
        assertEquals("2025-06-18", body.getString("protocolVersion"));
        assertEquals("Hi.", body.getString("instructions"));
        return result.headers().get(McpProtocolHandler.SESSION_HEADER);
    }

    private JSONObject call(McpProtocolHandler.Caller caller, String session, String tool, String arguments) {
        McpProtocolHandler.McpHttpResult result = handler.handle(caller, "POST", session, "2025-06-18",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"" + tool
                        + "\",\"arguments\":" + arguments + "}}");
        assertEquals(200, result.status());
        return new JSONObject(result.body()).getJSONObject("result");
    }

    @Test
    void listsTheSixTopicTools() {
        McpProtocolHandler.Caller caller = caller(GuideScopes.TOPICS_READ);
        String session = open(caller);
        McpProtocolHandler.McpHttpResult result = handler.handle(caller, "POST", session, null,
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        var tools = new JSONObject(result.body()).getJSONObject("result").getJSONArray("tools");
        assertEquals(6, tools.length());
        assertEquals("list_topic_spaces", tools.getJSONObject(0).getString("name"));
        assertEquals("create_topic", tools.getJSONObject(5).getString("name"));
    }

    @Test
    void requestsWithoutASessionAreRefused() {
        McpProtocolHandler.McpHttpResult result = handler.handle(caller(GuideScopes.TOPICS_READ), "POST", null, null,
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        assertEquals(400, result.status());
        McpProtocolHandler.McpHttpResult other = handler.handle(caller(GuideScopes.TOPICS_READ), "POST", "nope",
                null, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        assertEquals(404, other.status());
    }

    @Test
    void anotherUserCannotUseTheSession() {
        String session = open(caller(GuideScopes.TOPICS_READ));
        McpProtocolHandler.Caller stranger = new McpProtocolHandler.Caller(FakeTopicApi.user(99L), 1L,
                Set.of(GuideScopes.TOPICS_READ));
        assertEquals(404, handler.handle(stranger, "POST", session, null,
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}").status());
    }

    @Test
    void getTopicReturnsTheSameBodyAsTheService() {
        fake.addTopic(7, "seven", "Seven", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        McpProtocolHandler.Caller caller = caller(GuideScopes.TOPICS_READ);
        JSONObject result = call(caller, open(caller), "get_topic", "{\"topic\":\"seven\"}");
        assertFalse(result.getBoolean("isError"));
        assertEquals(fake.service.topic(fake.user, "seven").toString(),
                result.getJSONObject("structuredContent").toString());
    }

    @Test
    void writeToolNeedsTopicsWrite() {
        EsTopic topic = fake.addTopic(7, "seven", "Seven", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.adminOfOpen = true;
        McpProtocolHandler.Caller reader = caller(GuideScopes.TOPICS_READ, GuideScopes.COMMENTS);
        JSONObject result = call(reader, open(reader), "update_topic", "{\"topic\":\"seven\",\"expected_updated_at\":\""
                + ApiTime.format(topic.getUpdatedAt()) + "\",\"fields\":{\"topicSummary\":\"x\"}}");
        assertTrue(result.getBoolean("isError"));
        assertTrue(result.getJSONArray("content").getJSONObject(0).getString("text").contains("insufficient_scope"));
        assertTrue(fake.writes.isEmpty());
    }

    @Test
    void commentsOnlyTokenCannotRead() {
        McpProtocolHandler.Caller caller = caller(GuideScopes.COMMENTS);
        JSONObject result = call(caller, open(caller), "list_topic_spaces", "{}");
        assertTrue(result.getBoolean("isError"));
    }

    @Test
    void updateToolPassesTokenAndKeepsNulls() {
        EsTopic topic = fake.addTopic(7, "seven", "Seven", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        fake.adminOfOpen = true;
        McpProtocolHandler.Caller writer = caller(GuideScopes.TOPICS_WRITE);
        JSONObject result = call(writer, open(writer), "update_topic", "{\"topic\":\"7\",\"expected_updated_at\":\""
                + ApiTime.format(topic.getUpdatedAt()) + "\",\"fields\":{\"topicSummary\":null},\"dry_run\":true}");
        assertFalse(result.getBoolean("isError"), result.toString());
        assertEquals(77L, fake.lastTokenId);
        assertTrue(fake.lastFields.containsKey("topicSummary"));
    }

    @Test
    void createToolErrorsComeBackAsToolErrors() {
        fake.adminOfOpen = true;
        fake.addTopic(7, "seven", "Seven", fake.open, EsTopic.EsTopicStatus.ACTIVE);
        McpProtocolHandler.Caller writer = caller(GuideScopes.TOPICS_WRITE);
        JSONObject result = call(writer, open(writer), "create_topic",
                "{\"space\":\"open\",\"topic_code\":\"seven\",\"topic_name\":\"Again\",\"dry_run\":true}");
        assertTrue(result.getBoolean("isError"));
        JSONObject error = new JSONObject(result.getJSONArray("content").getJSONObject(0).getString("text"));
        assertEquals("duplicate", error.getString("error"));
        assertEquals(409, error.getInt("status"));
    }

    @Test
    void getIsNotAllowed() {
        assertEquals(405, handler.handle(caller(), "GET", null, null, null).status());
    }
}
