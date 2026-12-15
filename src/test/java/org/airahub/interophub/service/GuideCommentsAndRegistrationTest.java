package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideRegistrationService.UrlInput;
import org.airahub.interophub.service.GuideRows.AllowInsert;
import org.airahub.interophub.service.GuideRows.AllowRow;
import org.airahub.interophub.service.GuideRows.AllowToggle;
import org.airahub.interophub.service.GuideRows.AuditRow;
import org.airahub.interophub.service.GuideRows.CommentRow;
import org.airahub.interophub.service.GuideRows.Disposition;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.GuideRows.FlagRow;
import org.airahub.interophub.service.GuideRows.Person;
import org.airahub.interophub.service.GuideRows.RegistrationPlan;
import org.airahub.interophub.service.GuideRows.TopicRow;
import org.airahub.interophub.servlet.GuideApiServlet;
import org.airahub.interophub.servlet.GuideOpenServlet;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class GuideCommentsAndRegistrationTest {

    @Test
    void apiTimeAcceptsAnyIsoInstant() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Denver"));
            LocalDateTime stored = LocalDateTime.of(2026, 10, 30, 12, 0, 0);
            assertEquals(stored, ApiTime.parse("2026-10-30T18:00:00Z"));
            assertEquals(stored, ApiTime.parse("2026-10-30T18:00:00.000000Z"));
            assertEquals(stored, ApiTime.parse("2026-10-30T18:00:00+00:00"));
            assertThrows(DateTimeParseException.class, () -> ApiTime.parse("yesterday"));
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    void visibilityHidesAPrivateTopicAndReportsAnUnknownGuide() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addTopic(8, "GUIDE-PRIVATE-TEST", "PRIVATE");
        comments.addDocument("contextual-conditions", 7, true);
        comments.addDocument("guide-private-test", 8, true);
        User reader = user(2, false);
        User outsider = user(3, false);
        comments.view(2, 7);
        JSONObject publicGuide = comments.service.document(reader, "contextual-conditions");
        assertTrue(publicGuide.getJSONObject("permissions").getBoolean("canView"));
        assertEquals("CONTEXTUAL-CONDITIONS", publicGuide.getJSONObject("topic").getString("topicCode"));

        JSONObject hidden = comments.service.document(outsider, "guide-private-test");
        assertFalse(hidden.getJSONObject("permissions").getBoolean("canView"));
        assertFalse(hidden.getJSONObject("permissions").getBoolean("canComment"));
        assertTrue(hidden.isNull("topic"));

        GuideApiException missing = assertThrows(GuideApiException.class,
                () -> comments.service.document(reader, "missing-guide"));
        assertEquals("not_found", missing.getError());
    }

    @Test
    void aGroupOnlyGuideKeepsCommentsToItsReadersAndARemovedParticipantsCommentsStay() {
        MemoryComments comments = guide();
        comments.documents.get(0).audience = GuideAudience.SMALL_GROUP;
        User member = user(2, false);
        User outsider = user(3, false);
        User editor = user(5, false);
        comments.view(2, 7);
        comments.view(3, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        comments.group.add(2L);

        long id = comments.service.post(member, 9L, "contextual-conditions", comment("from the group")).thread()
                .getLong("id");
        assertTrue(comments.service.document(member, "contextual-conditions").getJSONObject("permissions")
                .getBoolean("canView"));
        JSONObject hidden = comments.service.document(outsider, "contextual-conditions");
        assertFalse(hidden.getJSONObject("permissions").getBoolean("canView"));
        assertFalse(hidden.getJSONObject("permissions").getBoolean("canComment"));
        assertEquals("forbidden", assertThrows(GuideApiException.class,
                () -> comments.service.post(outsider, 9L, "contextual-conditions", comment("no"))).getError());

        comments.group.remove(2L);
        assertEquals("forbidden", assertThrows(GuideApiException.class,
                () -> comments.service.post(member, 9L, "contextual-conditions", comment("again"))).getError());
        find(comments.service.list(editor, "contextual-conditions", null, null, null), id);
    }

    @Test
    void commentRulesCoverRepliesEditsWindowAndSomeoneElsesText() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addDocument("contextual-conditions", 7, true);
        User reader = user(2, false);
        User other = user(4, false);
        comments.view(2, 7);
        comments.view(4, 7);
        JSONObject thread = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).thread();
        long id = thread.getLong("id");
        JSONObject reply = comments.service.post(reader, 9L, "contextual-conditions",
                new JSONObject().put("parentCommentId", id).put("text", "a reply")).thread();
        long replyId = reply.getJSONArray("replies").getJSONObject(0).getLong("id");

        GuideApiException nested = assertThrows(GuideApiException.class, () -> comments.service.post(reader, 9L,
                "contextual-conditions", new JSONObject().put("parentCommentId", replyId).put("text", "no")));
        assertEquals("invalid_field", nested.getError());
        assertEquals("parentCommentId", nested.getField());

        comments.row(id).state = "CLOSED";
        GuideApiException closed = assertThrows(GuideApiException.class, () -> comments.service.post(reader, 9L,
                "contextual-conditions", new JSONObject().put("parentCommentId", id).put("text", "later")));
        assertEquals("invalid_state", closed.getError());

        comments.row(id).state = "WITHDRAWN";
        comments.row(id).withdrawnAt = LocalDateTime.now();
        GuideApiException withdrawn = assertThrows(GuideApiException.class, () -> comments.service.post(reader, 9L,
                "contextual-conditions", new JSONObject().put("parentCommentId", id).put("text", "later")));
        assertEquals("invalid_state", withdrawn.getError());

        comments.row(id).state = "OPEN";
        comments.row(id).withdrawnAt = null;
        GuideApiException someoneElse = assertThrows(GuideApiException.class,
                () -> comments.service.patch(other, 10L, id, new JSONObject().put("text", "nope")));
        assertEquals("forbidden", someoneElse.getError());

        comments.row(id).createdAt = LocalDateTime.now().minusDays(15);
        GuideApiException window = assertThrows(GuideApiException.class,
                () -> comments.service.patch(reader, 9L, id, new JSONObject().put("text", "too late")));
        assertEquals("edit_window_closed", window.getError());

        GuideApiException authorField = assertThrows(GuideApiException.class, () -> comments.service.patch(reader, 9L,
                id, new JSONObject().put("dispositionCode", "PERSUASIVE").put("text", "no")));
        assertEquals("forbidden", authorField.getError());
        assertEquals(403, authorField.getStatus());
        assertEquals("hello", comments.row(id).text);
    }

    @Test
    void sinceIncludesEditsRepliesWithdrawalsAndTombstones() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addDocument("contextual-conditions", 7, true);
        User reader = user(2, false);
        comments.view(2, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("first")).id();
        LocalDateTime start = comments.row(id).updatedAt.minusMinutes(1);
        comments.service.patch(reader, 9L, id, new JSONObject().put("text", "edited"));
        comments.service.post(reader, 9L, "contextual-conditions",
                new JSONObject().put("parentCommentId", id).put("text", "reply"));
        comments.service.withdraw(reader, 9L, id);

        long other = comments.service.post(reader, 9L, "contextual-conditions", comment("stays")).id();
        comments.row(other).updatedAt = start.minusHours(2);
        comments.row(other).deletedAt = LocalDateTime.now();
        comments.row(other).updatedAt = LocalDateTime.now();

        JSONObject listed = comments.service.list(reader, "contextual-conditions", "OPEN", null,
                ApiTime.format(start));
        JSONObject withdrawn = find(listed, id);
        assertEquals("WITHDRAWN", withdrawn.getString("state"));
        assertTrue(withdrawn.isNull("text"));
        assertEquals("reply", withdrawn.getJSONArray("replies").getJSONObject(0).getString("text"));
        JSONObject tombstone = find(listed, other);
        assertTrue(tombstone.getBoolean("deleted"));
        assertFalse(tombstone.has("text"));

        long fresh = comments.service.post(reader, 9L, "contextual-conditions", comment("fresh")).id();
        comments.row(fresh).updatedAt = start.minusHours(3);
        comments.service.post(reader, 9L, "contextual-conditions",
                new JSONObject().put("parentCommentId", fresh).put("text", "only a reply"));
        JSONObject replyOnly = comments.service.list(reader, "contextual-conditions", null, null, ApiTime.format(start));
        assertEquals("only a reply", find(replyOnly, fresh).getJSONArray("replies").getJSONObject(0).getString("text"));
        assertFalse(comments.audits.isEmpty());
    }

    @Test
    void mineMarksTheReadersOwnCommentsAndOutlastsTheEditWindow() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addDocument("contextual-conditions", 7, true);
        User reader = user(2, false);
        User other = user(3, false);
        comments.view(2, 7);
        comments.view(3, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("mine")).id();
        comments.service.post(other, 10L, "contextual-conditions",
                new JSONObject().put("parentCommentId", id).put("text", "theirs"));

        JSONObject asReader = find(comments.service.list(reader, "contextual-conditions", null, null, null), id);
        assertTrue(asReader.getBoolean("mine"));
        assertFalse(asReader.getJSONArray("replies").getJSONObject(0).getBoolean("mine"));
        JSONObject asOther = find(comments.service.list(other, "contextual-conditions", null, null, null), id);
        assertFalse(asOther.getBoolean("mine"));
        assertTrue(asOther.getJSONArray("replies").getJSONObject(0).getBoolean("mine"));

        comments.row(id).createdAt = LocalDateTime.now().minusDays(15);
        JSONObject late = find(comments.service.list(reader, "contextual-conditions", null, null, null), id);
        assertFalse(late.getJSONObject("permissions").getBoolean("canWithdraw"));
        assertTrue(late.getBoolean("mine"));
    }

    @Test
    void registrationUrlRulesAllowlistAndDryRun() {
        MemoryRegistration registration = new MemoryRegistration();
        registration.prefixes.add("https://immregistries.github.io/");
        registration.localhostMode = true;
        registration.topic(7, "CONTEXTUAL-CONDITIONS");
        User author = user(5, false);
        User admin = user(1, true);
        registration.globalAdmin = false;

        GuideApiException refused = assertThrows(GuideApiException.class, () -> registration.service.create(author, 3L,
                "API", false, "CONTEXTUAL-CONDITIONS", "other-guide", "Other", null,
                List.of(new UrlInput("https://evil.example/guide", "Release"))));
        assertEquals("url_not_approved", refused.getError());
        assertEquals(0, registration.persistCount);

        registration.globalAdmin = true;
        registration.service.create(admin, 4L, "API", false, "CONTEXTUAL-CONDITIONS", "admin-guide", "Admin", null,
                List.of(new UrlInput("https://evil.example/guide", "Release")));
        assertEquals(1, registration.documents.size());

        registration.globalAdmin = false;
        JSONObject dry = registration.service.create(author, 3L, "API", true, "CONTEXTUAL-CONDITIONS",
                "checked-guide", "Checked", null,
                List.of(new UrlInput("https://immregistries.github.io/checked/", "Release")));
        assertTrue(dry.getBoolean("dryRun"));
        assertEquals(1, dry.getJSONObject("allowlistChanges").getJSONArray("added").length());
        assertEquals(1, registration.persistCount);
        assertNull(registration.document("checked-guide"));

        JSONObject created = registration.service.create(author, 3L, "API", false, "CONTEXTUAL-CONDITIONS",
                "checked-guide", "Checked", "https://github.com/example/checked",
                List.of(new UrlInput("https://immregistries.github.io/checked/", "Release")));
        assertFalse(created.getBoolean("dryRun"));
        assertEquals("API", registration.changes.get(registration.changes.size() - 1).source);
        assertEquals(3L, registration.changes.get(registration.changes.size() - 1).tokenId);
        assertTrue(registration.changes.get(registration.changes.size() - 1).changesJson.contains("documentKey"));
        assertTrue(registration.allowEnabled("https://immregistries.github.io/checked/"));

        registration.allow("http://localhost:8001/", true);
        registration.service.create(author, 3L, "API", false, "CONTEXTUAL-CONDITIONS", "local-guide", "Local", null,
                List.of(new UrlInput("http://localhost:8001/guide/", "Local")));
        registration.service.update(author, 3L, "API", false, "checked-guide", false, null, false, null, true, List.of(),
                false, null);
        assertFalse(registration.allowEnabled("https://immregistries.github.io/checked/"));
        assertTrue(registration.allowEnabled("http://localhost:8001/"));

        GuideApiException duplicate = assertThrows(GuideApiException.class, () -> registration.service.create(author, 3L,
                "API", false, "CONTEXTUAL-CONDITIONS", "copy-guide", "Copy", null,
                List.of(new UrlInput("https://evil.example/guide", "Release"))));
        assertEquals("duplicate", duplicate.getError());

        registration.localhostMode = false;
        GuideApiException devOff = assertThrows(GuideApiException.class, () -> registration.service.create(author, 3L,
                "API", false, "CONTEXTUAL-CONDITIONS", "dev-off", "Dev", null,
                List.of(new UrlInput("http://localhost:9/guide", "Local"))));
        assertEquals("invalid_field", devOff.getError());
    }

    @Test
    void hostingSwitchesViewUrlsAndOpenKeepsTheCommentFragment() throws Exception {
        MemoryRegistration registration = new MemoryRegistration();
        registration.localhostMode = false;
        registration.publicBase = "https://hub.example/hub";
        registration.topic(7, "CONTEXTUAL-CONDITIONS");
        User author = user(5, false);

        JSONObject created = registration.service.create(author, 3L, "API", false, "CONTEXTUAL-CONDITIONS",
                "hosted-guide", "Hosted", null, List.of(), "HUB");
        assertEquals("HUB", created.getString("hosting"));
        assertEquals("https://hub.example/hub/guide/view/hosted-guide/latest/",
                created.getJSONArray("urls").getJSONObject(0).getString("url"));
        assertEquals("https://hub.example/hub/guide/view/hosted-guide/main/",
                created.getJSONArray("urls").getJSONObject(1).getString("url"));
        String prefix = "https://hub.example/hub/guide/view/hosted-guide/";
        assertTrue(registration.allowEnabled(prefix));
        assertFalse(registration.allowEnabled("https://hub.example/hub/guide/view/hosted-guide/latest/"));
        assertFalse(registration.allowEnabled("https://hub.example/hub/guide/view/hosted-guide/main/"));
        assertFalse(registration.allowEnabled("https://hub.example/hub/guide/view/"));
        AuthFlowService auth = new AuthFlowService();
        assertTrue(auth.returnToMatchesAllowlist(prefix,
                "https://hub.example/hub/guide/view/hosted-guide/v0.3.0/"));
        assertFalse(auth.returnToMatchesAllowlist(prefix,
                "https://hub.example/hub/guide/view/other-guide/v0.3.0/"));
        assertFalse(created.toString().contains("public_id"));

        GuideOpenServlet open = new GuideOpenServlet(registration.service);
        Captured captured = new Captured();
        HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
                new Class<?>[] { HttpServletRequest.class },                 (proxy, method, args) -> switch (method.getName()) {
                    case "getMethod" -> "GET";
                    case "getParameter" -> switch ((String) args[0]) {
                        case "doc" -> "hosted-guide";
                        case "comment" -> "15";
                        default -> null;
                    };
                    case "getContextPath" -> "";
                    default -> defaultValue(method.getReturnType());
                });
        HttpServletResponse response = (HttpServletResponse) Proxy.newProxyInstance(
                HttpServletResponse.class.getClassLoader(), new Class<?>[] { HttpServletResponse.class },
                (proxy, method, args) -> switch (method.getName()) {
                    case "setStatus" -> {
                        captured.status = (Integer) args[0];
                        yield null;
                    }
                    case "setHeader" -> {
                        if ("Location".equals(args[0])) {
                            captured.location = (String) args[1];
                        }
                        yield null;
                    }
                    default -> defaultValue(method.getReturnType());
                });
        open.service(request, response);
        assertEquals(302, captured.status);
        assertEquals("https://hub.example/hub/guide/view/hosted-guide/latest/?interophub=signin#comment-15",
                captured.location);

        registration.service.update(author, 3L, "API", false, "hosted-guide", false, null, false, null, false,
                List.of(), true, false, false, null);
        assertEquals("HUB", registration.document("hosted-guide").hosting);
        assertFalse(registration.allowEnabled(prefix));

        registration.service.update(author, 3L, "API", false, "hosted-guide", false, null, false, null, false,
                List.of(), true, true, true, "EXTERNAL");
        assertEquals("EXTERNAL", registration.document("hosted-guide").hosting);
        assertTrue(registration.document("hosted-guide").urls.isEmpty());
        assertFalse(registration.allowEnabled(prefix));
        assertFalse(registration.allowEnabled("https://hub.example/hub/guide/view/hosted-guide/latest/"));
        assertFalse(registration.allowEnabled("https://hub.example/hub/guide/view/hosted-guide/main/"));
    }

    @Test
    void postedFieldsAreRejectedByName() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addDocument("contextual-conditions", 7, true);
        User reader = user(2, false);
        comments.view(2, 7);

        GuideApiException empty = assertThrows(GuideApiException.class, () -> comments.service.post(reader, 9L,
                "contextual-conditions", comment("   ")));
        assertEquals("invalid_field", empty.getError());
        assertEquals("text", empty.getField());

        GuideApiException longText = assertThrows(GuideApiException.class, () -> comments.service.post(reader, 9L,
                "contextual-conditions", comment("x".repeat(4001))));
        assertEquals("text", longText.getField());

        JSONObject longSnippet = comment("ok").put("snippet", "s".repeat(121));
        GuideApiException snippet = assertThrows(GuideApiException.class,
                () -> comments.service.post(reader, 9L, "contextual-conditions", longSnippet));
        assertEquals("snippet", snippet.getField());

        JSONObject badAnchor = comment("ok").put("anchor", "not an anchor");
        GuideApiException anchor = assertThrows(GuideApiException.class,
                () -> comments.service.post(reader, 9L, "contextual-conditions", badAnchor));
        assertEquals("anchor", anchor.getField());
        assertTrue(comments.rows.isEmpty());
    }

    @Test
    void staleExpectedUpdatedAtConflictsWithoutSaving() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addDocument("contextual-conditions", 7, true);
        User reader = user(2, false);
        comments.view(2, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).id();
        int audits = comments.audits.size();
        GuideApiException conflict = assertThrows(GuideApiException.class, () -> comments.service.patch(reader, 9L,
                id, new JSONObject().put("text", "changed").put("expectedUpdatedAt", "2020-01-01T00:00:00Z")));
        assertEquals("conflict", conflict.getError());
        assertTrue(conflict.getCurrentJson().contains("\"text\":\"hello\""));
        assertEquals("hello", comments.row(id).text);
        assertEquals(audits, comments.audits.size());
    }

    @Test
    void inactiveDocumentRefusesCommentWrites() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addDocument("contextual-conditions", 7, false);
        User reader = user(2, false);
        comments.view(2, 7);
        GuideApiException inactive = assertThrows(GuideApiException.class,
                () -> comments.service.post(reader, 9L, "contextual-conditions", comment("no")));
        assertEquals("document_inactive", inactive.getError());
    }

    @Test
    void guideTokenCannotRegisterAGuide() throws Exception {
        MemoryRegistration registration = new MemoryRegistration();
        GuideApiServlet servlet = new GuideApiServlet(new GuideCommentService(new MemoryComments().store()),
                registration.service, null);
        Captured captured = new Captured();
        HttpServletRequest request = request(captured);
        HttpServletResponse response = response(captured);
        servlet.service(request, response);
        captured.writer.flush();
        String body = captured.bytes.toString(StandardCharsets.UTF_8);
        assertEquals(403, captured.status);
        assertTrue(body.contains("insufficient_scope"));
        assertTrue(body.contains("topics:write"));
        assertEquals(0, registration.persistCount);
    }

    @Test
    void authorDispositionChangeNoteCloseAndReopen() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).id();
        String since = ApiTime.format(comments.row(id).updatedAt);

        GuideApiException missingNote = assertThrows(GuideApiException.class, () -> comments.service.patch(author, 8L,
                id, new JSONObject().put("dispositionCode", "PERSUASIVE")));
        assertEquals("invalid_field", missingNote.getError());
        assertEquals("changeNote", missingNote.getField());
        assertEquals("OPEN", comments.row(id).state);
        assertNull(comments.row(id).dispositionCode);
        int before = comments.audits.size();
        comments.service.patch(author, 8L, id, new JSONObject()
                .put("dispositionCode", "PERSUASIVE").put("changeNote", "First note"));
        assertEquals(3, comments.audits.size() - before);

        for (String code : List.of("PERSUASIVE", "PERSUASIVE_MOD", "NOT_PERSUASIVE", "NOT_PERSUASIVE_MOD",
                "NOT_RELATED", "FUTURE_USE", "QUESTION_ANSWERED")) {
            JSONObject disposed = comments.service.patch(author, 8L, id, new JSONObject()
                    .put("dispositionCode", code).put("changeNote", "Noted for " + code));
            assertEquals("DISPOSED", disposed.getString("state"));
            assertEquals(code, disposed.getJSONObject("disposition").getString("code"));
            assertEquals("Noted for " + code, disposed.getString("changeNote"));
        }
        JSONObject replaced = comments.service.patch(author, 8L, id,
                new JSONObject().put("dispositionCode", "PERSUASIVE"));
        assertEquals("PERSUASIVE", replaced.getJSONObject("disposition").getString("code"));
        assertEquals("Noted for QUESTION_ANSWERED", replaced.getString("changeNote"));

        JSONObject cleared = comments.service.patch(author, 8L, id,
                new JSONObject().put("dispositionCode", JSONObject.NULL));
        assertEquals("OPEN", cleared.getString("state"));
        assertTrue(cleared.isNull("disposition"));
        assertTrue(cleared.isNull("changeNote"));
        assertNull(comments.row(id).disposedAt);

        comments.service.patch(author, 8L, id, new JSONObject()
                .put("dispositionCode", "PERSUASIVE").put("changeNote", "Kept"));
        JSONObject closed = comments.service.patch(author, 8L, id, new JSONObject().put("state", "CLOSED"));
        assertEquals("CLOSED", closed.getString("state"));
        assertTrue(closed.getJSONObject("permissions").getBoolean("canClose"));
        assertFalse(closed.getJSONObject("permissions").getBoolean("canReply"));
        assertFalse(closed.isNull("closedAt"));
        GuideApiException replyClosed = assertThrows(GuideApiException.class, () -> comments.service.post(reader, 9L,
                "contextual-conditions", new JSONObject().put("parentCommentId", id).put("text", "too late")));
        assertEquals("invalid_state", replyClosed.getError());

        JSONObject reopened = comments.service.patch(author, 8L, id, new JSONObject().put("state", "OPEN"));
        assertEquals("DISPOSED", reopened.getString("state"));
        assertTrue(reopened.isNull("closedAt"));
        assertEquals("PERSUASIVE", reopened.getJSONObject("disposition").getString("code"));

        comments.service.patch(author, 8L, id, new JSONObject().put("dispositionCode", JSONObject.NULL));
        comments.service.patch(author, 8L, id, new JSONObject().put("state", "CLOSED"));
        JSONObject reopenedOpen = comments.service.patch(author, 8L, id, new JSONObject().put("state", "OPEN"));
        assertEquals("OPEN", reopenedOpen.getString("state"));

        JSONObject seen = comments.service.list(reader, "contextual-conditions", null, null, since);
        assertEquals("OPEN", find(seen, id).getString("state"));
        assertFalse(auditsFor(comments, id, "dispositionCode").isEmpty());
        assertFalse(auditsFor(comments, id, "changeNote").isEmpty());
        assertFalse(auditsFor(comments, id, "state").isEmpty());
    }

    @Test
    void authorCanCloseOrReopenAClosedComment() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).id();
        assertTrue(find(comments.service.list(author, "contextual-conditions", null, null, null), id)
                .getJSONObject("permissions").getBoolean("canClose"));

        JSONObject disposed = comments.service.patch(author, 8L, id, new JSONObject()
                .put("dispositionCode", "PERSUASIVE").put("changeNote", "Noted"));
        assertTrue(disposed.getJSONObject("permissions").getBoolean("canClose"));
        JSONObject closed = comments.service.patch(author, 8L, id, new JSONObject().put("state", "CLOSED"));
        assertTrue(closed.getJSONObject("permissions").getBoolean("canClose"));
        assertFalse(find(comments.service.list(reader, "contextual-conditions", "CLOSED", null, null), id)
                .getJSONObject("permissions").getBoolean("canClose"));

        long withdrawnId = comments.service.post(reader, 9L, "contextual-conditions", comment("going")).id();
        comments.service.withdraw(reader, 9L, withdrawnId);
        JSONObject withdrawn = comments.service.list(author, "contextual-conditions", "WITHDRAWN", null, null);
        assertFalse(find(withdrawn, withdrawnId).getJSONObject("permissions").getBoolean("canClose"));
    }

    @Test
    void dispositionAndCloseAreRefusedOnClosedAndWithdrawn() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).id();
        comments.service.patch(author, 8L, id, new JSONObject()
                .put("dispositionCode", "NOT_RELATED").put("changeNote", "Aside"));
        comments.service.patch(author, 8L, id, new JSONObject().put("state", "CLOSED"));

        GuideApiException closedDisposition = assertThrows(GuideApiException.class, () -> comments.service.patch(author,
                8L, id, new JSONObject().put("dispositionCode", "PERSUASIVE").put("changeNote", "No")));
        assertEquals("invalid_state", closedDisposition.getError());
        GuideApiException closedAgain = assertThrows(GuideApiException.class,
                () -> comments.service.patch(author, 8L, id, new JSONObject().put("state", "CLOSED")));
        assertEquals("invalid_state", closedAgain.getError());
        GuideApiException badState = assertThrows(GuideApiException.class,
                () -> comments.service.patch(author, 8L, id, new JSONObject().put("state", "DISPOSED")));
        assertEquals("invalid_field", badState.getError());
        assertEquals("state", badState.getField());
        assertEquals("NOT_RELATED", comments.row(id).dispositionCode);

        long withdrawnId = comments.service.post(reader, 9L, "contextual-conditions", comment("going")).id();
        comments.service.withdraw(reader, 9L, withdrawnId);
        GuideApiException withdrawn = assertThrows(GuideApiException.class, () -> comments.service.patch(author, 8L,
                withdrawnId, new JSONObject().put("dispositionCode", "PERSUASIVE").put("changeNote", "No")));
        assertEquals("invalid_state", withdrawn.getError());
        GuideApiException closeWithdrawn = assertThrows(GuideApiException.class,
                () -> comments.service.patch(author, 8L, withdrawnId, new JSONObject().put("state", "CLOSED")));
        assertEquals("invalid_state", closeWithdrawn.getError());
        GuideApiException reopenWithdrawn = assertThrows(GuideApiException.class,
                () -> comments.service.patch(author, 8L, withdrawnId, new JSONObject().put("state", "OPEN")));
        assertEquals("invalid_state", reopenWithdrawn.getError());
        long stillOpen = comments.service.post(reader, 9L, "contextual-conditions", comment("still open")).id();
        GuideApiException openAgain = assertThrows(GuideApiException.class,
                () -> comments.service.patch(author, 8L, stillOpen, new JSONObject().put("state", "OPEN")));
        assertEquals("invalid_state", openAgain.getError());
        comments.service.patch(author, 8L, stillOpen, new JSONObject()
                .put("dispositionCode", "PERSUASIVE").put("changeNote", "Set"));
        GuideApiException reopenDisposed = assertThrows(GuideApiException.class,
                () -> comments.service.patch(author, 8L, stillOpen, new JSONObject().put("state", "OPEN")));
        assertEquals("invalid_state", reopenDisposed.getError());
    }

    @Test
    void reattachIsAllowedInEveryStateExceptDeleted() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        long open = comments.service.post(reader, 9L, "contextual-conditions", comment("open")).id();
        long disposed = comments.service.post(reader, 9L, "contextual-conditions", comment("disposed")).id();
        comments.service.patch(author, 8L, disposed, new JSONObject()
                .put("dispositionCode", "FUTURE_USE").put("changeNote", "Later"));
        long closed = comments.service.post(reader, 9L, "contextual-conditions", comment("closed")).id();
        comments.service.patch(author, 8L, closed, new JSONObject().put("state", "CLOSED"));
        long withdrawn = comments.service.post(reader, 9L, "contextual-conditions", comment("withdrawn")).id();
        comments.service.withdraw(reader, 9L, withdrawn);
        for (long id : List.of(open, disposed, closed, withdrawn)) {
            JSONObject moved = comments.service.patch(author, 8L, id, new JSONObject()
                    .put("anchor", "consent-requirements").put("blockIndex", 2).put("snippet", "Rewritten block"));
            assertEquals("consent-requirements", moved.getString("anchor"));
            assertEquals(2, moved.getInt("blockIndex"));
            assertEquals("Rewritten block", moved.getString("snippet"));
            assertFalse(auditsFor(comments, id, "anchor").isEmpty());
        }
        comments.row(open).deletedAt = java.time.LocalDateTime.now();
        GuideApiException deleted = assertThrows(GuideApiException.class, () -> comments.service.patch(author, 8L, open,
                new JSONObject().put("anchor", "other-anchor")));
        assertEquals("not_found", deleted.getError());
        GuideApiException anchorRequired = assertThrows(GuideApiException.class, () -> comments.service.patch(author,
                8L, disposed, new JSONObject().put("snippet", "no anchor")));
        assertEquals("invalid_field", anchorRequired.getError());
        assertEquals("anchor", anchorRequired.getField());
        assertEquals("Rewritten block", comments.row(disposed).snippet);
    }

    @Test
    void repliesRefuseAuthorFieldsAndAMixedRefusalSavesNothing() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).id();
        long replyId = comments.service.post(reader, 9L, "contextual-conditions",
                new JSONObject().put("parentCommentId", id).put("text", "a reply")).id();
        int audits = comments.audits.size();
        for (String field : List.of("dispositionCode", "changeNote", "state", "anchor", "blockIndex", "snippet")) {
            JSONObject body = new JSONObject().put(field, "dispositionCode".equals(field) ? "PERSUASIVE" : "OPEN");
            if ("blockIndex".equals(field)) {
                body = new JSONObject().put(field, 1);
            }
            JSONObject sent = body;
            GuideApiException refused = assertThrows(GuideApiException.class,
                    () -> comments.service.patch(author, 8L, replyId, sent));
            assertEquals("invalid_field", refused.getError());
            assertEquals(field, refused.getField());
        }
        assertEquals("a reply", comments.row(replyId).text);
        assertEquals(audits, comments.audits.size());

        String anchor = comments.row(id).anchor;
        GuideApiException mixed = assertThrows(GuideApiException.class, () -> comments.service.patch(author, 8L, id,
                new JSONObject().put("dispositionCode", "PERSUASIVE").put("anchor", "consent-requirements")
                        .put("text", "rewritten by the author")));
        assertEquals("forbidden", mixed.getError());
        assertEquals("hello", comments.row(id).text);
        assertEquals(anchor, comments.row(id).anchor);
        assertNull(comments.row(id).dispositionCode);
        assertEquals(audits, comments.audits.size());
        GuideApiException noteAndMove = assertThrows(GuideApiException.class, () -> comments.service.patch(author, 8L, id,
                new JSONObject().put("dispositionCode", "PERSUASIVE").put("anchor", "consent-requirements")));
        assertEquals("invalid_field", noteAndMove.getError());
        assertEquals("changeNote", noteAndMove.getField());
        assertEquals(anchor, comments.row(id).anchor);
        assertNull(comments.row(id).dispositionCode);

        GuideApiException noteOnly = assertThrows(GuideApiException.class, () -> comments.service.patch(author, 8L, id,
                new JSONObject().put("changeNote", "Nothing to attach this to")));
        assertEquals("invalid_field", noteOnly.getError());
        assertEquals("changeNote", noteOnly.getField());
    }

    @Test
    void deleteCascadesToRepliesAndShowsATombstone() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).id();
        long replyId = comments.service.post(reader, 9L, "contextual-conditions",
                new JSONObject().put("parentCommentId", id).put("text", "a reply")).id();
        long otherReply = comments.service.post(author, 8L, "contextual-conditions",
                new JSONObject().put("parentCommentId", id).put("text", "another")).id();
        String since = ApiTime.format(comments.row(id).updatedAt);
        GuideApiException readerDelete = assertThrows(GuideApiException.class,
                () -> comments.service.delete(reader, 9L, replyId));
        assertEquals("forbidden", readerDelete.getError());
        assertNull(comments.row(replyId).deletedAt);

        comments.service.delete(author, 8L, otherReply);
        JSONObject afterReply = comments.service.list(reader, "contextual-conditions", null, null, since);
        JSONArray replies = find(afterReply, id).getJSONArray("replies");
        boolean replyTombstone = false;
        for (int i = 0; i < replies.length(); i++) {
            if (replies.getJSONObject(i).getLong("id") == otherReply) {
                replyTombstone = replies.getJSONObject(i).getBoolean("deleted");
            }
        }
        assertTrue(replyTombstone);
        assertEquals(author.getUserId(), comments.row(otherReply).deletedByUserId);
        assertFalse(find(afterReply, id).getBoolean("deleted"));

        comments.service.delete(author, 8L, id);
        JSONObject afterThread = comments.service.list(reader, "contextual-conditions", null, null, since);
        JSONObject tombstone = find(afterThread, id);
        assertTrue(tombstone.getBoolean("deleted"));
        assertFalse(tombstone.has("text"));
        assertNotNull(comments.row(id).deletedAt);
        assertNotNull(comments.row(replyId).deletedAt);
        assertEquals(author.getUserId(), comments.row(id).deletedByUserId);
        assertFalse(auditsFor(comments, id, "deleted").isEmpty());
        assertFalse(auditsFor(comments, replyId, "deleted").isEmpty());
        GuideApiException gone = assertThrows(GuideApiException.class,
                () -> comments.service.delete(author, 8L, id));
        assertEquals("not_found", gone.getError());
    }

    @Test
    void reviewFlagsCreateRepeatClearAndStayOnePerAnchor() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        GuideCommentService.FlagResult created = comments.service.flag(author, "contextual-conditions",
                new JSONObject().put("anchor", "consent-requirements").put("note", "Please review"));
        assertEquals(201, created.status());
        long id = created.flag().getLong("id");
        GuideCommentService.FlagResult repeated = comments.service.flag(author, "contextual-conditions",
                new JSONObject().put("anchor", "consent-requirements").put("note", "Please review the rewrite"));
        assertEquals(200, repeated.status());
        assertEquals(id, repeated.flag().getLong("id"));
        assertEquals("Please review the rewrite", repeated.flag().getString("note"));
        comments.service.flag(author, "contextual-conditions",
                new JSONObject().put("anchor", "secure-transport").put("note", "Second area"));
        JSONObject listed = comments.service.list(reader, "contextual-conditions", null, null, null);
        assertEquals(2, listed.getJSONArray("reviewFlags").length());

        comments.service.clearFlag(author, "contextual-conditions", id);
        comments.service.clearFlag(author, "contextual-conditions", id);
        JSONObject after = comments.service.list(reader, "contextual-conditions", null, null, null);
        assertEquals(1, after.getJSONArray("reviewFlags").length());
        assertEquals("secure-transport", after.getJSONArray("reviewFlags").getJSONObject(0).getString("anchor"));
        JSONObject cleared = comments.service.reviewFlags(reader, "contextual-conditions", "true");
        assertEquals(2, cleared.getJSONArray("reviewFlags").length());
        int clearedCount = 0;
        for (int i = 0; i < cleared.getJSONArray("reviewFlags").length(); i++) {
            if (!cleared.getJSONArray("reviewFlags").getJSONObject(i).isNull("clearedAt")) {
                clearedCount++;
            }
        }
        assertEquals(1, clearedCount);
        GuideApiException badQuery = assertThrows(GuideApiException.class,
                () -> comments.service.reviewFlags(reader, "contextual-conditions", "yes"));
        assertEquals("invalid_request", badQuery.getError());
        GuideApiException again = assertThrows(GuideApiException.class,
                () -> comments.service.flag(reader, "contextual-conditions",
                        new JSONObject().put("anchor", "secure-transport").put("note", "no")));
        assertEquals("forbidden", again.getError());
        assertEquals(403, again.getStatus());
    }

    @Test
    void readersAreForbiddenOnEveryAuthorAction() {
        MemoryComments comments = guide();
        User reader = user(2, false);
        User author = user(5, false);
        comments.view(2, 7);
        comments.view(5, 7);
        comments.edit(5, 7);
        long id = comments.service.post(reader, 9L, "contextual-conditions", comment("hello")).id();
        GuideCommentService.FlagResult flag = comments.service.flag(author, "contextual-conditions",
                new JSONObject().put("anchor", "secure-transport").put("note", "Look here"));
        assertForbidden(() -> comments.service.patch(reader, 9L, id,
                new JSONObject().put("dispositionCode", "PERSUASIVE").put("changeNote", "No")));
        assertForbidden(() -> comments.service.patch(reader, 9L, id, new JSONObject().put("changeNote", "No")));
        assertForbidden(() -> comments.service.patch(reader, 9L, id, new JSONObject().put("state", "CLOSED")));
        assertForbidden(() -> comments.service.patch(reader, 9L, id, new JSONObject().put("anchor", "other-anchor")));
        assertForbidden(() -> comments.service.delete(reader, 9L, id));
        assertForbidden(() -> comments.service.flag(reader, "contextual-conditions",
                new JSONObject().put("anchor", "other-anchor").put("note", "No")));
        assertForbidden(() -> comments.service.clearFlag(reader, "contextual-conditions", flag.flag().getLong("id")));
        assertEquals("OPEN", comments.row(id).state);
        assertNull(comments.row(id).deletedAt);
        assertFalse(comments.flag(flag.flag().getLong("id")).cleared());
    }

    private static void assertForbidden(org.junit.jupiter.api.function.Executable action) {
        GuideApiException forbidden = assertThrows(GuideApiException.class, action);
        assertEquals("forbidden", forbidden.getError());
        assertEquals(403, forbidden.getStatus());
    }

    private static MemoryComments guide() {
        MemoryComments comments = new MemoryComments();
        comments.addTopic(7, "CONTEXTUAL-CONDITIONS", "PUBLIC");
        comments.addDocument("contextual-conditions", 7, true);
        return comments;
    }

    private static List<AuditRow> auditsFor(MemoryComments comments, long commentId, String field) {
        List<AuditRow> matched = new ArrayList<>();
        for (AuditRow audit : comments.audits) {
            if (audit.commentId != null && audit.commentId == commentId && field.equals(audit.field)) {
                matched.add(audit);
            }
        }
        return matched;
    }

    private static JSONObject comment(String text) {
        return new JSONObject().put("anchor", "secure-transport").put("blockIndex", 1).put("text", text);
    }

    private static JSONObject find(JSONObject listed, long id) {
        for (int i = 0; i < listed.getJSONArray("comments").length(); i++) {
            JSONObject row = listed.getJSONArray("comments").getJSONObject(i);
            if (row.getLong("id") == id) {
                return row;
            }
        }
        throw new AssertionError("missing " + id + " in " + listed);
    }

    private static User user(long id, boolean admin) {
        User user = new User();
        user.setUserId(id);
        user.setIsAdmin(admin);
        user.setDisplayName("Person " + id);
        user.setOrganization("Example");
        return user;
    }

    private static HttpServletRequest request(Captured captured) {
        User caller = user(2, false);
        return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
                new Class<?>[] { HttpServletRequest.class }, (proxy, method, args) -> switch (method.getName()) {
                    case "getMethod" -> "POST";
                    case "getRequestURI" -> "/api/guides";
                    case "getContextPath" -> "";
                    case "getAttribute" -> {
                        String name = (String) args[0];
                        if (GuideRequestAuth.USER.equals(name)) {
                            yield caller;
                        }
                        if (GuideRequestAuth.SCOPES.equals(name)) {
                            yield Set.of(GuideScopes.COMMENTS);
                        }
                        yield null;
                    }
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static HttpServletResponse response(Captured captured) {
        captured.writer = new PrintWriter(new OutputStreamWriter(captured.bytes, StandardCharsets.UTF_8), true);
        return (HttpServletResponse) Proxy.newProxyInstance(HttpServletResponse.class.getClassLoader(),
                new Class<?>[] { HttpServletResponse.class }, (proxy, method, args) -> switch (method.getName()) {
                    case "setStatus" -> {
                        captured.status = (Integer) args[0];
                        yield null;
                    }
                    case "setHeader", "addHeader", "setContentType", "setCharacterEncoding" -> null;
                    case "getWriter" -> captured.writer;
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (type.equals(boolean.class)) {
            return false;
        }
        if (type.equals(int.class)) {
            return 0;
        }
        if (type.equals(long.class)) {
            return 0L;
        }
        return null;
    }

    private static final class Captured {
        int status;
        String location;
        final java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        PrintWriter writer;
    }

    private static final class MemoryComments implements GuideCommentService.Store {
        final GuideCommentService service = new GuideCommentService(this);
        final List<DocumentRow> documents = new ArrayList<>();
        final List<TopicRow> topics = new ArrayList<>();
        final List<CommentRow> rows = new ArrayList<>();
        final List<AuditRow> audits = new ArrayList<>();
        final List<FlagRow> flags = new ArrayList<>();
        final Set<String> viewable = new java.util.HashSet<>();
        final Set<String> editors = new java.util.HashSet<>();
        final Set<Long> group = new java.util.HashSet<>();
        long nextId = 1;
        GuideCommentService.Store store() {
            return this;
        }

        void addTopic(long id, String code, String visibility) {
            TopicRow topic = new TopicRow();
            topic.id = id;
            topic.code = code;
            topic.name = code;
            topic.visibility = visibility;
            topics.add(topic);
        }

        void addDocument(String key, long topicId, boolean active) {
            DocumentRow document = new DocumentRow();
            document.id = topicId;
            document.documentKey = key;
            document.topicId = topicId;
            document.title = key;
            document.active = active;
            documents.add(document);
        }

        void view(long userId, long topicId) {
            viewable.add(userId + ":" + topicId);
        }

        void edit(long userId, long topicId) {
            editors.add(userId + ":" + topicId);
        }

        CommentRow row(long id) {
            return comment(id);
        }

        @Override
        public DocumentRow documentByKey(String key) {
            return documents.stream().filter(document -> key.equals(document.documentKey)).findFirst().orElse(null);
        }

        @Override
        public DocumentRow documentById(long id) {
            return documents.stream().filter(document -> document.id != null && document.id == id).findFirst().orElse(null);
        }

        @Override
        public TopicRow topic(long topicId) {
            return topics.stream().filter(topic -> topic.id == topicId).findFirst().orElse(null);
        }

        @Override
        public boolean canView(User user, TopicRow topic) {
            return user != null && viewable.contains(user.getUserId() + ":" + topic.id);
        }

        @Override
        public boolean canEdit(User user, TopicRow topic) {
            return user != null && (Boolean.TRUE.equals(user.getIsAdmin())
                    || editors.contains(user.getUserId() + ":" + topic.id));
        }

        @Override
        public boolean inAudience(User user, DocumentRow document) {
            return user != null && group.contains(user.getUserId());
        }

        @Override
        public Person personOf(User user) {
            return GuidePeople.of(user);
        }

        @Override
        public Map<Long, Person> people(java.util.Collection<Long> userIds) {
            Map<Long, Person> people = new HashMap<>();
            for (Long userId : userIds) {
                people.put(userId, new Person(userId, "Person " + userId, "Example"));
            }
            return people;
        }

        @Override
        public List<Disposition> dispositions() {
            return List.of(
                    new Disposition("PERSUASIVE", "Persuasive"),
                    new Disposition("PERSUASIVE_MOD", "Persuasive with Modification"),
                    new Disposition("NOT_PERSUASIVE", "Not Persuasive"),
                    new Disposition("NOT_PERSUASIVE_MOD", "Not Persuasive with Modification"),
                    new Disposition("NOT_RELATED", "Not Related"),
                    new Disposition("FUTURE_USE", "Considered for Future Use"),
                    new Disposition("QUESTION_ANSWERED", "Considered – Question Answered"));
        }

        @Override
        public List<CommentRow> comments(long documentId) {
            return rows.stream().filter(row -> row.documentId == documentId).toList();
        }

        @Override
        public List<FlagRow> activeFlags(long documentId) {
            return flags(documentId, false);
        }

        @Override
        public List<FlagRow> flags(long documentId, boolean includeCleared) {
            return flags.stream()
                    .filter(flag -> flag.documentId == documentId && (includeCleared || !flag.cleared()))
                    .toList();
        }

        @Override
        public FlagRow flag(long id) {
            return flags.stream().filter(flag -> flag.id != null && flag.id == id).findFirst().orElse(null);
        }

        @Override
        public FlagRow activeFlag(long documentId, String anchor) {
            return flags.stream()
                    .filter(flag -> flag.documentId == documentId && anchor.equals(flag.anchor) && !flag.cleared())
                    .findFirst().orElse(null);
        }

        @Override
        public void insertFlag(FlagRow row) {
            row.id = nextId++;
            flags.add(row);
        }

        @Override
        public void saveFlag(FlagRow row) {
        }

        @Override
        public CommentRow comment(long id) {
            return rows.stream().filter(row -> row.id != null && row.id == id).findFirst().orElse(null);
        }

        @Override
        public void insertComment(CommentRow row, CommentRow parent, List<AuditRow> audits) {
            row.id = nextId++;
            rows.add(row);
            this.audits.addAll(audits);
        }

        @Override
        public void updateComment(CommentRow row, CommentRow parent, List<AuditRow> audits) {
            this.audits.addAll(audits);
        }

        @Override
        public void updateComments(List<CommentRow> rows, List<AuditRow> audits) {
            this.audits.addAll(audits);
        }

        @Override
        public String topicUrl(long topicId) {
            return "http://localhost:8080/hub/es/topic/" + topicId;
        }

        @Override
        public TopicReferenceDigest digest(long documentId) {
            Map<Long, String> names = new LinkedHashMap<>();
            for (CommentRow row : comments(documentId)) {
                names.putIfAbsent(row.userId, "User " + row.userId);
            }
            return TopicReferenceDigest.of(comments(documentId), flags(documentId, false), names);
        }
    }

    private static final class MemoryRegistration implements GuideRegistrationService.Store {
        final GuideRegistrationService service = new GuideRegistrationService(this);
        final Map<String, DocumentRow> documents = new HashMap<>();
        final Map<String, TopicRow> topics = new HashMap<>();
        final List<AllowRow> allowlist = new ArrayList<>();
        final List<String> prefixes = new ArrayList<>();
        final List<RegistrationPlan> changes = new ArrayList<>();
        boolean localhostMode;
        boolean globalAdmin;
        String publicBase = "http://localhost:8080/hub";
        int persistCount;
        long nextId = 1;
        long nextAllow = 1;

        void topic(long id, String code) {
            TopicRow topic = new TopicRow();
            topic.id = id;
            topic.code = code;
            topic.name = code;
            topic.visibility = "PUBLIC";
            topics.put(code, topic);
        }

        void allow(String url, boolean enabled) {
            AllowRow row = new AllowRow();
            row.allowId = nextAllow++;
            row.baseUrl = url;
            row.enabled = enabled;
            allowlist.add(row);
        }

        boolean allowEnabled(String url) {
            return allowlist.stream().anyMatch(row -> url.equals(row.baseUrl) && row.enabled);
        }

        DocumentRow document(String key) {
            return documents.get(key);
        }

        @Override
        public TopicRow topicByCode(String code) {
            return topics.get(code);
        }

        @Override
        public TopicRow topicById(long id) {
            return topics.values().stream().filter(topic -> topic.id == id).findFirst().orElse(null);
        }

        @Override
        public DocumentRow documentByKey(String key) {
            return documents.get(key);
        }

        @Override
        public List<DocumentRow> documentsByTopic(long topicId) {
            return documents.values().stream().filter(document -> document.topicId == topicId).toList();
        }

        @Override
        public Long documentIdForUrl(String url) {
            for (DocumentRow document : documents.values()) {
                for (var binding : document.urls) {
                    if (url.equals(binding.url)) {
                        return document.id;
                    }
                }
            }
            return null;
        }

        @Override
        public List<String> enabledPrefixes() {
            return prefixes;
        }

        @Override
        public List<AllowRow> allowlist() {
            return allowlist;
        }

        @Override
        public boolean canEdit(User user, TopicRow topic) {
            return true;
        }

        @Override
        public boolean canView(User user, TopicRow topic) {
            return true;
        }

        @Override
        public boolean globalAdmin(User user) {
            return globalAdmin && user != null && Boolean.TRUE.equals(user.getIsAdmin());
        }

        @Override
        public boolean localhostMode() {
            return localhostMode;
        }

        @Override
        public Person personOf(User user) {
            return GuidePeople.of(user);
        }

        @Override
        public List<Disposition> dispositions() {
            return List.of(new Disposition("PERSUASIVE", "Persuasive"));
        }

        @Override
        public String topicUrl(long topicId) {
            return "http://localhost:8080/hub/es/topic/" + topicId;
        }

        @Override
        public String publicBaseUrl() {
            return publicBase;
        }

        @Override
        public void persist(RegistrationPlan plan) {
            persistCount++;
            if (plan.document.id == null) {
                plan.document.id = nextId++;
            }
            for (AllowInsert insert : plan.inserts) {
                AllowRow row = new AllowRow();
                row.allowId = nextAllow++;
                row.baseUrl = insert.url;
                row.enabled = insert.enabled;
                allowlist.add(row);
                for (var binding : plan.urls) {
                    String owned = binding.ownedAllowUrl != null ? binding.ownedAllowUrl : binding.url;
                    if (binding.insertNew && insert.url.equals(owned)) {
                        binding.allowId = row.allowId;
                    }
                }
            }
            for (AllowToggle toggle : plan.toggles) {
                for (AllowRow row : allowlist) {
                    if (toggle.allowId == row.allowId) {
                        row.enabled = toggle.enabled;
                    }
                }
            }
            plan.document.urls = plan.urls;
            documents.put(plan.document.documentKey, plan.document);
            if (plan.changesJson != null) {
                changes.add(plan);
            }
        }
    }
}
