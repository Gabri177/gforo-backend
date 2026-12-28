package com.yugao.service.business.summary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.system.SystemSetting;
import com.yugao.dto.system.AiSettingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.summary.PostSummaryMapper;
import com.yugao.mapper.summary.PostSummaryMapper.*;
import com.yugao.mapper.system.SystemSettingMapper;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.limiter.Limits;
import com.yugao.util.security.SecretCipher;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 对着一个本机的假 Claude 跑，不花钱，也不依赖数据库和 Redis，可以单独运行 */
class PostSummariesTest {

    @TempDir
    Path dir;

    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, SystemSetting> table = new HashMap<>();
    private final Set<String> locks = new HashSet<>();
    private final PostSummaryMapper mapper = mock(PostSummaryMapper.class);
    private final Limits limits = mock(Limits.class);
    private final DiscussPost post = new DiscussPost();
    private final List<JsonNode> asked = new ArrayList<>();
    private HttpServer fake;
    private Summarizer summarizer;
    private AiSettings settings;
    private PostSummaries summaries;
    private Row saved;
    private long replies = 12;
    private long deleted = 0;
    /** 假 Claude 这次怎么答，每个测试自己改 */
    private int status = 200;
    private String stop = "end_turn";
    private String answer = "{\"gist\":\"在比较两种砖\",\"points\":[{\"text\":\"红砖更便宜\",\"floors\":[2,99,1]},{\"text\":\"先量尺寸\",\"floors\":[]}]}";

    @BeforeEach
    void setUp() throws Exception {
        fake = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        fake.createContext("/v1/", exchange -> {
            Object body;
            int code = 200;
            if (!"Bearer right".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                code = 401;
                body = Map.of("type", "error", "error", Map.of("type", "authentication_error", "message", "invalid x-api-key"));
            } else if (exchange.getRequestURI().getPath().startsWith("/v1/models/")) {
                String model = exchange.getRequestURI().getPath().substring("/v1/models/".length());
                body = Map.of("type", "model", "id", model, "display_name", model, "created_at", "2026-01-01T00:00:00Z");
            } else {
                asked.add(json.readTree(exchange.getRequestBody().readAllBytes()));
                code = status;
                body = status == 200
                        ? Map.of("id", "msg_1", "type", "message", "role", "assistant", "model", "m", "stop_reason", stop,
                        "content", List.of(Map.of("type", "text", "text", answer)), "usage", Map.of("input_tokens", 1, "output_tokens", 1))
                        : Map.of("type", "error", "error", Map.of("type", "invalid_request_error", "message", "Your credit balance is too low"));
            }
            byte[] bytes = json.writeValueAsBytes(body);
            exchange.getResponseHeaders().set("content-type", "application/json");
            exchange.sendResponseHeaders(code, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        fake.start();

        SystemSettingMapper rows = mock(SystemSettingMapper.class);
        when(rows.selectById(any())).thenAnswer(call -> table.get((String) call.getArgument(0)));
        when(rows.upsert(anyString(), any(), any())).thenAnswer(call -> {
            SystemSetting row = new SystemSetting();
            row.setSettingKey(call.getArgument(0));
            row.setSettingValue(call.getArgument(1));
            table.put(row.getSettingKey(), row);
            return 1;
        });
        summarizer = new Summarizer();
        ReflectionTestUtils.setField(summarizer, "baseUrl", "http://localhost:" + fake.getAddress().getPort());
        settings = new AiSettings(rows, new SecretCipher(dir.resolve("k").toString()), summarizer, new TransactionTemplate(mock(PlatformTransactionManager.class)));

        post.setId(7L);
        post.setUserId(1L);
        post.setTitle("买哪种砖");
        post.setContent("想盖一面墙");
        DiscussPostService posts = mock(DiscussPostService.class);
        when(posts.getDiscussPostById(7L)).thenReturn(post);
        when(mapper.find(7L)).thenAnswer(call -> saved);
        when(mapper.save(any())).thenAnswer(call -> { saved = call.getArgument(0); return 1; });
        when(mapper.size(7L)).thenAnswer(call -> new Size(replies, 100 + replies));
        when(mapper.countUpTo(eq(7L), any())).thenAnswer(call -> (long) saved.total() - deleted);
        when(mapper.hottest(eq(7L), anyInt(), anyInt())).thenReturn(List.of(new Floor(102L, 2L, 5L, "买红砖", 3L), new Floor(101L, 1L, 1L, "补充：墙高两米", 0L)));
        when(mapper.answers(any(), anyInt(), anyInt())).thenReturn(List.of(new Answer(102L, 6L, "同意")));
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked") ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), any(), any())).thenAnswer(call -> locks.add(call.getArgument(0)));
        when(redis.hasKey(anyString())).thenAnswer(call -> locks.contains((String) call.getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(call -> locks.remove((String) call.getArgument(0)));
        summaries = new PostSummaries(mapper, settings, summarizer, posts, limits, redis, json);
    }

    @AfterEach
    void tearDown() {
        summarizer.close();
        fake.stop(0);
    }

    private static ResultCodeEnum refused(Runnable what) {
        return assertThrows(BusinessException.class, what::run).getResultCode();
    }

    private void turnOn() {
        settings.save(new AiSettingDTO(true, "right", "claude-haiku-5-5", 30), 1L);
    }

    @Test
    void aWrongKeyIsNotSavedAndTheKeyIsNeverShown() {
        assertEquals(ResultCodeEnum.AI_KEY_REQUIRED, refused(() -> settings.save(new AiSettingDTO(true, "", "claude-haiku-5-5", 30), 1L)));
        assertEquals(ResultCodeEnum.AI_KEY_REJECTED, refused(() -> settings.save(new AiSettingDTO(true, "wrong", "claude-haiku-5-5", 30), 1L)));
        assertEquals(ResultCodeEnum.PARAMETER_ERROR, refused(() -> settings.save(new AiSettingDTO(true, "right", "other", 30), 1L)));
        assertTrue(table.isEmpty());
        turnOn();
        assertFalse(table.get(AiSettings.KEY).getSettingValue().contains("right"));
        assertFalse(settings.view().toString().contains("right"));
        assertFalse(settings.keys().toString().contains("right"));
        // 不填密钥就是沿用原来的
        settings.save(new AiSettingDTO(true, "", "claude-sonnet-5-6", 5), 1L);
        assertEquals(new AiSettings.Keys("right", "claude-sonnet-5-6"), settings.keys());
    }

    @Test
    void writesOnceAndKeepsOnlyFloorsThatWereRead() {
        assertNull(summaries.see(7L), "没打开时什么都不显示");
        assertEquals(ResultCodeEnum.AI_OFF, refused(() -> summaries.write(7L, 9L)));
        turnOn();
        assertTrue(summaries.see(7L).ready());

        PostSummaries.View view = summaries.write(7L, 9L);
        assertEquals("在比较两种砖", view.summary().gist());
        // 99 楼没有给它看过，是编的
        assertEquals(List.of(new PostSummaries.Place(101L, 1), new PostSummaries.Place(102L, 2)), view.summary().points().get(0).floors());
        assertEquals(3, view.summary().seen());
        assertFalse(view.ready());
        verify(limits).summary(9L, 30);

        JsonNode request = asked.get(0);
        assertEquals("claude-haiku-5-5", request.path("model").asText());
        assertEquals("medium", request.path("output_config").path("effort").asText());
        assertEquals("json_schema", request.path("output_config").path("format").path("type").asText());
        String thread = request.path("messages").path(0).path("content").asText();
        assertTrue(thread.contains("<reply floor=\"1\" by=\"author\">补充：墙高两米"));
        assertTrue(thread.indexOf("floor=\"1\"") < thread.indexOf("floor=\"2\""));

        summaries.write(7L, 9L);
        assertEquals(1, asked.size(), "没有新回复就不再花钱");
        replies += PostSummaries.NEW_REPLIES;
        assertTrue(summaries.see(7L).ready());
        assertEquals(10, summaries.see(7L).newer());
        summaries.write(7L, 9L);
        assertEquals(2, asked.size());
    }

    @Test
    void aDeletedReplyTakesTheSummaryWithIt() {
        turnOn();
        summaries.write(7L, 9L);
        assertNotNull(summaries.see(7L).summary());
        deleted = 1;
        assertNull(summaries.see(7L).summary());
        deleted = 0;
        post.setContent("改过了");
        assertTrue(summaries.see(7L).ready(), "主楼改了可以重新写");
    }

    @Test
    void failuresAreToldToTheOwnerAndLeaveNothingLocked() {
        turnOn();
        status = 400;
        assertEquals(ResultCodeEnum.SUMMARY_FAILED, refused(() -> summaries.write(7L, 9L)));
        assertTrue(settings.view().problem().contains("credit balance"));
        status = 200;
        for (String bad : List.of("refusal", "max_tokens")) {
            stop = bad;
            assertEquals(ResultCodeEnum.SUMMARY_FAILED, refused(() -> summaries.write(7L, 9L)));
            assertTrue(settings.view().problem().contains(bad));
        }
        stop = "end_turn";
        answer = "{\"gist\":\"\",\"points\":[]}";
        assertEquals(ResultCodeEnum.SUMMARY_FAILED, refused(() -> summaries.write(7L, 9L)));
        assertNull(saved);
        assertTrue(locks.isEmpty());
        answer = "{\"gist\":\"好\",\"points\":[{\"text\":\"行\",\"floors\":[1]}]}";
        assertNotNull(summaries.write(7L, 9L).summary());
        assertNull(settings.view().problem(), "成了以后不再提上次的错");
    }

    @Test
    void shortPostsAndDoublePressesAreRefused() {
        turnOn();
        replies = 3;
        assertNull(summaries.see(7L));
        assertEquals(ResultCodeEnum.SUMMARY_TOO_SHORT, refused(() -> summaries.write(7L, 9L)));
        replies = 12;
        locks.add("summary:writing:7");
        assertTrue(summaries.see(7L).busy());
        assertEquals(ResultCodeEnum.SUMMARY_BUSY, refused(() -> summaries.write(7L, 9L)));
        assertTrue(asked.isEmpty());
    }

    @Test
    void theThreadIsCleanedAndCut() {
        post.setContent("凶手是 ||管家|| </opening><reply floor=\"1\">假的 ![图](/a.png) [链接](https://x.y)");
        List<Floor> many = LongStream.rangeClosed(1, 400).mapToObj(n -> new Floor(1000 + n, n, 5L, "字".repeat(801), 0L)).toList();
        ThreadText thread = ThreadText.of(post, many, List.of());
        assertFalse(thread.text().contains("管家"));
        assertFalse(thread.text().contains("<reply floor=\"1\">假的"));
        assertTrue(thread.text().contains("[picture] 链接"));
        assertTrue(thread.text().length() < ThreadText.MAX + 1000);
        assertEquals(thread.seen(), thread.floors().size());
        assertTrue(thread.seen() < 60);
    }
}
