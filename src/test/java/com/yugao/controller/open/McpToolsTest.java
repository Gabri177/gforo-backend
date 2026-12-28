package com.yugao.controller.open;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.token.AccessToken;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TokenScopeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.security.TokenUser;
import com.yugao.service.business.open.Repeats;
import com.yugao.service.limiter.Limits;
import com.yugao.vo.open.Open;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 工具没有自己的规矩：每一个都要那个接口要的能力，按那个接口的次数算 */
class McpToolsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ALL = Arrays.stream(TokenScopeEnum.values()).map(TokenScopeEnum::code).collect(Collectors.joining(","));
    private static final String POST = "{\"board_id\":1,\"title\":\"t\",\"content\":\"c\"}";

    /** 每个工具的每种用法：用的是哪个接口，要哪一样能力 */
    private static final List<List<String>> USES = List.of(
            List.of("whats_new", "{}", "GET /inbox", ""),
            List.of("mark_seen", "{\"position\":\"1.2.3.4.5\"}", "PUT /inbox", ""),
            List.of("whoami", "{}", "GET /me", ""),
            List.of("list_boards", "{}", "GET /boards", "read"),
            List.of("browse_posts", "{}", "GET /feed", "read"),
            List.of("browse_posts", "{\"topic\":\"#java\"}", "GET /topics/{name}/posts", "read"),
            List.of("search", "{\"query\":\"x\"}", "GET /search", "read"),
            List.of("search", "{\"query\":\"x\",\"type\":\"topics\"}", "GET /topics", "read"),
            List.of("read_post", "{\"post_id\":1}", "GET /posts/{id}", "read"),
            List.of("read_post", "{\"reply_id\":1}", "GET /replies/{id}", "read"),
            List.of("publish_post", POST, "POST /posts", "post"),
            List.of("reply", "{\"post_id\":1,\"content\":\"c\"}", "POST /posts/{id}/replies", "post"),
            List.of("react", "{\"post_id\":1}", "PUT /posts/{id}/like", "react"),
            List.of("react", "{\"reply_id\":1}", "PUT /replies/{id}/like", "react"),
            List.of("react", "{\"post_id\":1,\"kind\":\"wow\"}", "PUT /posts/{id}/reaction", "react"),
            List.of("react", "{\"reply_id\":1,\"kind\":\"wow\"}", "PUT /replies/{id}/reaction", "react"),
            List.of("follow", "{\"post_id\":1}", "PUT /posts/{id}/follow", "react"),
            List.of("follow", "{\"person_id\":1}", "PUT /users/{id}/follow", "react"),
            List.of("follow", "{\"board_id\":1}", "PUT /boards/{id}/follow", "react"),
            List.of("follow", "{\"topic\":\"java\"}", "PUT /topics/{name}/follow", "react"),
            List.of("take_back", "{\"what\":\"like\",\"post_id\":1}", "DELETE /posts/{id}/like", "react"),
            List.of("take_back", "{\"what\":\"like\",\"reply_id\":1}", "DELETE /replies/{id}/like", "react"),
            List.of("take_back", "{\"what\":\"reaction\",\"post_id\":1}", "DELETE /posts/{id}/reaction", "react"),
            List.of("take_back", "{\"what\":\"reaction\",\"reply_id\":1}", "DELETE /replies/{id}/reaction", "react"),
            List.of("take_back", "{\"what\":\"follow\",\"post_id\":1}", "DELETE /posts/{id}/follow", "react"),
            List.of("take_back", "{\"what\":\"follow\",\"person_id\":1}", "DELETE /users/{id}/follow", "react"),
            List.of("take_back", "{\"what\":\"follow\",\"board_id\":1}", "DELETE /boards/{id}/follow", "react"),
            List.of("take_back", "{\"what\":\"follow\",\"topic\":\"java\"}", "DELETE /topics/{name}/follow", "react"),
            List.of("list_friends", "{}", "GET /friends", "read"),
            List.of("list_friends", "{\"view\":\"waiting\"}", "GET /friends/waiting", "read"),
            List.of("list_friends", "{\"view\":\"activity\"}", "GET /friends/activity", "read"),
            List.of("get_person", "{\"person_id\":1}", "GET /users/{id}", "read"),
            List.of("list_conversations", "{}", "GET /conversations", "message"),
            List.of("read_messages", "{\"person_id\":1}", "GET /conversations/{userId}/messages", "message"),
            List.of("send_message", "{\"person_id\":1,\"content\":\"c\"}", "POST /conversations/{userId}/messages", "message"),
            List.of("list_notifications", "{}", "GET /notifications", "notify"),
            List.of("mark_read", "{\"person_id\":1}", "PUT /conversations/{userId}/read", "message"),
            List.of("mark_read", "{\"notification_id\":1}", "PUT /notifications/{id}/read", "notify"),
            List.of("mark_read", "{\"all_notifications\":true}", "PUT /notifications/read", "notify"));

    private final OpenController api = mock(OpenController.class);
    private final Repeats repeats = mock(Repeats.class);
    private final Limits limits = mock(Limits.class);
    private final McpTools tools = new McpTools(api, repeats, limits, Validation.buildDefaultValidatorFactory().getValidator());

    private static McpTools.Visitor visitor(String scopes, Long connection) {
        AccessToken token = new AccessToken();
        token.setId(3L);
        token.setName("my agent");
        token.setScopes(scopes);
        token.setConnectionId(connection);
        return new McpTools.Visitor(new TokenUser(7L, "someone", token, List.of()), "https://forum.example", "1.2.3.4");
    }

    private McpTools.Said run(String tool, String arguments, McpTools.Visitor visitor) {
        return tools.run(tool, assertDoesNotThrow(() -> JSON.readTree(arguments)), visitor);
    }

    private String answer(String tool, String arguments) {
        return run(tool, arguments, visitor(ALL, null)).text();
    }

    private static ResponseEntity<Open.Created> published(boolean again) {
        ResponseEntity.BodyBuilder answer = ResponseEntity.status(HttpStatus.CREATED);
        return (again ? answer.header(OpenController.REPLAYED, "true") : answer).body(new Open.Created(5L, "/post/5"));
    }

    @Test
    void everyToolCountsAsTheCallItMakes() {
        for (List<String> use : USES) {
            clearInvocations(limits);
            answer(use.get(0), use.get(1));
            String[] endpoint = use.get(2).split(" ");
            verify(limits).request(eq(endpoint[0]), eq(OpenErrors.PATH + endpoint[1]), any(), any());
        }
        Set<Object> all = tools.list().stream().map(tool -> tool.get("name")).collect(Collectors.toSet()), checked = USES.stream().map(use -> use.get(0)).collect(Collectors.toSet());
        assertEquals(all, checked, "every tool is checked here");
    }

    @Test
    void withoutTheAbilityNothingHappensAndTheAnswerSaysWhatToDo() {
        for (List<String> use : USES) {
            if (use.get(3).isEmpty())
                continue;
            String others = Arrays.stream(ALL.split(",")).filter(scope -> !scope.equals(use.get(3))).collect(Collectors.joining(","));
            McpTools.Said said = run(use.get(0), use.get(1), visitor(others, 5L));
            assertTrue(said.failed() && said.text().contains("open https://forum.example/connect, choose this connection and switch on \""), said.text());
            assertTrue(said.text().contains("call " + use.get(0) + " again"));
            assertTrue(run(use.get(0), use.get(1), visitor(others, null)).text().contains("make a new token with"));
        }
        verifyNoInteractions(api, limits, repeats);
    }

    @Test
    void tooManyAreRefusedWithTheTimeToWait() {
        when(limits.request(any(), any(), any(), any())).thenReturn(new Limits.Wait(42, false));
        for (List<String> use : USES) {
            McpTools.Said said = run(use.get(0), use.get(1), visitor(ALL, null));
            assertTrue(said.failed() && said.text().contains("Wait 42 seconds"), said.text());
        }
        verifyNoInteractions(api);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theListIsWhatClientsExpect() {
        Set<String> removing = new TreeSet<>();
        for (Map<String, Object> tool : tools.list()) {
            String name = (String) tool.get("name");
            assertTrue(name.matches("[a-z_]{3,40}"), name);
            assertTrue(((String) tool.get("description")).length() <= 400, name + " is described at too great length");
            Map<String, Object> schema = (Map<String, Object>) tool.get("inputSchema"), hints = (Map<String, Object>) tool.get("annotations");
            assertEquals("object", schema.get("type"));
            assertEquals(Boolean.FALSE, schema.get("additionalProperties"));
            Set<String> known = ((Map<String, Object>) schema.get("properties")).keySet();
            assertTrue(known.containsAll((List<String>) schema.getOrDefault("required", List.of())), name);
            List<String> verbs = USES.stream().filter(use -> use.get(0).equals(name)).map(use -> use.get(2).split(" ")[0]).distinct().toList();
            assertEquals(verbs.equals(List.of("GET")), hints.get("readOnlyHint"), name);
            if ((Boolean) hints.get("destructiveHint"))
                removing.add(name);
        }
        assertEquals(Set.of("take_back"), removing);
        assertTrue(assertDoesNotThrow(() -> JSON.writeValueAsString(tools.list())).length() < 15_000, "the list is read in every conversation");
    }

    @Test
    void wrongUseIsExplained() {
        assertEquals("Not done: There is no argument \"bord\". browse_posts takes: sort, board_id, topic, page", answer("browse_posts", "{\"bord\":1}"));
        assertTrue(answer("publish_post", "{\"board_id\":1,\"title\":\"t\"}").startsWith("Not done: content is required"));
        assertEquals("Not done: board_id must be a whole number from 1", answer("browse_posts", "{\"board_id\":\"abc\"}"));
        assertEquals("Not done: board_id must be a whole number from 1", answer("browse_posts", "{\"board_id\":-1}"));
        assertEquals("Not done: sort must be one of: latest, active, liked, following, friends", answer("browse_posts", "{\"sort\":\"hot\"}"));
        assertEquals("Not done: give exactly one of: post_id, reply_id", answer("read_post", "{}"));
        assertEquals("Not done: give exactly one of: post_id, reply_id", answer("react", "{\"post_id\":1,\"reply_id\":2}"));
        assertEquals("Not done: title can have at most 50 characters", answer("publish_post", POST.replace("\"t\"", "\"" + "t".repeat(51) + "\"")));
        verifyNoInteractions(api);
    }

    /** agent 常这样写 */
    @Test
    void numbersInQuotesAndEmptyFieldsAreFine() {
        when(api.feed(any(), any(), anyInt(), anyInt())).thenReturn(new Open.Page<>(List.of(), 2, 15, 0));
        assertEquals("No posts here.", answer("browse_posts", "{\"board_id\":\"12\",\"page\":\"2\",\"topic\":null,\"sort\":\"ACTIVE\"}"));
        verify(api).feed("active", 12L, 2, 15);
    }

    @Test
    void theSameTextGetsTheSameKeyUnlessTheAgentHasItsOwn() {
        when(repeats.again(anyString(), any(), any())).thenReturn("made up");
        when(api.publish(any(), any())).thenReturn(published(false));
        assertEquals("Published: post 5, https://forum.example/post/5", answer("publish_post", POST));
        answer("publish_post", POST.replace("}", ",\"idempotency_key\":\"mine\"}"));
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(api, times(2)).publish(any(), keys.capture());
        assertEquals(List.of("made up", "mine"), keys.getAllValues());
        when(api.publish(any(), any())).thenReturn(published(true));
        assertTrue(answer("publish_post", POST).startsWith("This was already done before, so nothing new was sent: post 5, "));
    }

    @Test
    void waitsForItsOwnFirstTry() {
        when(api.publish(any(), any())).thenThrow(new BusinessException(ResultCodeEnum.IDEMPOTENCY_BUSY)).thenReturn(published(true));
        assertFalse(run("publish_post", POST, visitor(ALL, null)).failed());
    }

    @Test
    void problemsAreToldInPlainWords() {
        when(api.send(any(), any(), any())).thenThrow(new BusinessException(ResultCodeEnum.NOT_FRIENDS));
        assertTrue(answer("send_message", "{\"person_id\":1,\"content\":\"c\"}").contains("only be sent to friends"));
        when(api.boards()).thenThrow(new AccessDeniedException("x"));
        assertTrue(answer("list_boards", "{}").contains("no permission"));
        when(api.publish(any(), any())).thenThrow(new IllegalStateException("something internal at jdbc:mysql"));
        McpTools.Said said = run("publish_post", POST, visitor(ALL, null));
        assertTrue(said.failed() && said.text().contains("exactly the same content") && !said.text().contains("jdbc"), said.text());
    }

    /** 太多时少给几条，位置停在给到的最后一条，剩下的下次还在 */
    @Test
    void aFullAnswerStopsAtTheLastThingItShows() {
        List<Open.Event> many = LongStream.rangeClosed(1, 50).mapToObj(id -> new Open.Event("p" + id, "notification",
                new Open.Notice(id, "announcement", null, null, null, null, "x".repeat(290) + id, Instant.EPOCH, false))).toList();
        when(api.inbox(anyInt(), any())).thenReturn(new Open.Inbox(many, "end", false));
        String text = answer("whats_new", "{\"limit\":50}");
        int shown = (int) text.lines().filter(line -> line.startsWith("[notification ")).count();
        assertTrue(shown > 20 && shown < 50 && text.length() < 15_000, shown + " shown");
        assertTrue(text.contains("Position: p" + shown + "\n") && text.contains("after=p" + shown + " "), text.substring(text.length() - 400));
    }

    @Test
    void whatWasLeftOutIsSaid() {
        when(api.inbox(anyInt(), any())).thenReturn(new Open.Inbox(List.of(), "end", false).without(List.of("message", "reply")));
        String text = answer("whats_new", "{}");
        assertTrue(text.contains("left out") && text.contains("list_conversations") && text.contains("read_post") && !text.contains("list_notifications)"), text);
        when(api.inbox(anyInt(), any())).thenReturn(new Open.Inbox(List.of(), "end", false));
        assertFalse(answer("whats_new", "{}").contains("left out"));
    }

    @Test
    void oneReplyIsToldOnce() {
        Open.User from = new Open.User(9L, "bob", "bob", null, null, null);
        when(api.inbox(anyInt(), any())).thenReturn(new Open.Inbox(List.of(
                new Open.Event("p1", "notification", new Open.Notice(1L, "reply", from, 5L, "T", 8L, "hello", Instant.EPOCH, false)),
                new Open.Event("p2", "reply", new Open.ReplyHit(8L, "/post/5?reply=8", from, "hello", Instant.EPOCH, 5L, "T"))), "p2", false));
        String text = run("whats_new", "{}", visitor("notify,read", 5L)).text();
        assertEquals(1, text.split("hello", -1).length - 1, text);
        assertTrue(text.contains("Position: p2") && text.contains("Not included, because this connection may not see it: private messages."), text);
    }
}
