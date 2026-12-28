package com.yugao.controller.open;

import com.yugao.dto.open.OpenRequests.FollowPost;
import com.yugao.dto.open.OpenRequests.NewMessage;
import com.yugao.dto.open.OpenRequests.NewPost;
import com.yugao.dto.open.OpenRequests.NewReaction;
import com.yugao.dto.open.OpenRequests.NewReply;
import com.yugao.dto.open.OpenRequests.NewUpload;
import com.yugao.dto.open.OpenRequests.Seen;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.open.Inbox;
import com.yugao.service.business.open.Repeats;
import com.yugao.service.business.open.OpenApi;
import com.yugao.vo.open.Open;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/**
 * 开放接口第一版，给命令行工具、机器人和 agent 用，网址不会变。只认令牌，见 TokenAuthenticationFilter。
 * 每个接口写明要令牌上的哪一样（scope:），会改东西的还要本人有对应的权限。
 * 加了接口，也要写进 resources/open/openapi.json，有测试会对。
 */
@RestController
@RequestMapping("/open/v1")
@RequiredArgsConstructor
public class OpenController {

    private static final String ONCE = "Idempotency-Key";
    static final String REPLAYED = "Idempotent-Replay";

    private final OpenApi api;
    private final Repeats repeats;
    private final Inbox inbox;

    private static int page(int page) {
        return Math.min(Math.max(page, 1), 100_000);
    }

    private static int size(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    private static <T> ResponseEntity<T> created(Repeats.Done<T> done) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.CREATED);
        if (done.replayed())
            response.header(REPLAYED, "true");
        return response.body(done.value());
    }

    @GetMapping(value = "/openapi.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Resource> description() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic()).body(new ClassPathResource("open/openapi.json"));
    }

    /** 没有这个接口。不写的话，会走到网站自己的错误格式。 */
    @RequestMapping("/**")
    public void nothing() {
        throw new BusinessException(ResultCodeEnum.NO_SUCH_ENDPOINT);
    }

    // —— 我、别人。令牌只要有效，就能知道自己是谁
    @GetMapping("/me")
    public Open.Me me() {
        return api.whoAmI();
    }

    /** 上次之后有什么新的。令牌看得到什么就给什么，所以不另外要哪一样。给了不算看过，要用下面那个说收到了 */
    @GetMapping("/inbox")
    public Open.Inbox inbox(@RequestParam(name = "limit", defaultValue = "50") int limit, @RequestParam(name = "since", required = false) String since) {
        return inbox.read(since, size(limit));
    }

    @PutMapping("/inbox")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@Validated @RequestBody Seen seen) {
        inbox.seen(seen.next());
    }

    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/users/{id}")
    public Open.Profile user(@PathVariable("id") Long id) {
        return api.profile(id);
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @PutMapping("/users/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void followUser(@PathVariable("id") Long id) {
        api.followUser(id, true);
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @DeleteMapping("/users/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfollowUser(@PathVariable("id") Long id) {
        api.followUser(id, false);
    }

    // —— 板块、帖子
    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/boards")
    public List<Open.Board> boards() {
        return api.boards();
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @PutMapping("/boards/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void followBoard(@PathVariable("id") Long id) {
        api.followBoard(id, true);
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @DeleteMapping("/boards/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfollowBoard(@PathVariable("id") Long id) {
        api.followBoard(id, false);
    }

    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/feed")
    public Open.Page<Open.PostItem> feed(@RequestParam(name = "sort", defaultValue = "latest") String sort, @RequestParam(name = "board", required = false) Long board,
                                         @RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.feed(sort, board, page(page), size(size));
    }

    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/posts/{id}")
    public Open.Post post(@PathVariable("id") Long id, @RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size,
                          @RequestParam(name = "newestFirst", defaultValue = "false") boolean newestFirst, @RequestParam(name = "onlyAuthor", defaultValue = "false") boolean onlyAuthor) {
        return api.post(id, page(page), size(size), newestFirst, onlyAuthor);
    }

    @PreAuthorize("hasAuthority('scope:post') and hasAuthority('post:publish')")
    @PostMapping("/posts")
    public ResponseEntity<Open.Created> publish(@Validated @RequestBody NewPost post, @RequestHeader(name = ONCE, required = false) String key) {
        return created(repeats.run(key, "post", post, Open.Created.class, () -> api.publish(post)));
    }

    @PreAuthorize("hasAuthority('scope:post') and hasAnyAuthority('comment:publish:topost', 'comment:publish:tocomment')")
    @PostMapping("/posts/{id}/replies")
    public ResponseEntity<Open.Created> reply(@PathVariable("id") Long id, @Validated @RequestBody NewReply reply, @RequestHeader(name = ONCE, required = false) String key) {
        return created(repeats.run(key, "reply " + id, reply, Open.Created.class, () -> api.reply(id, reply)));
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @PutMapping("/posts/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void followPost(@PathVariable("id") Long id, @RequestBody(required = false) FollowPost how) {
        api.followPost(id, true, how != null && how.onlyAuthor());
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @DeleteMapping("/posts/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfollowPost(@PathVariable("id") Long id) {
        api.followPost(id, false, false);
    }

    @PreAuthorize("hasAuthority('scope:react') and hasAuthority('like:post')")
    @PutMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void likePost(@PathVariable("id") Long id) {
        api.likePost(id, true);
    }

    @PreAuthorize("hasAuthority('scope:react') and hasAuthority('like:post')")
    @DeleteMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlikePost(@PathVariable("id") Long id) {
        api.likePost(id, false);
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @PutMapping("/posts/{id}/reaction")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reactToPost(@PathVariable("id") Long id, @Validated @RequestBody NewReaction reaction) {
        api.reactToPost(id, reaction.kind());
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @DeleteMapping("/posts/{id}/reaction")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void takeBackPostReaction(@PathVariable("id") Long id) {
        api.reactToPost(id, null);
    }

    // —— 回复
    /** 只看这一条所在的那层楼 */
    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/replies/{id}")
    public Open.Post reply(@PathVariable("id") Long id) {
        return api.around(id);
    }

    @PreAuthorize("hasAuthority('scope:react') and hasAuthority('like:comment')")
    @PutMapping("/replies/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void likeReply(@PathVariable("id") Long id) {
        api.likeReply(id, true);
    }

    @PreAuthorize("hasAuthority('scope:react') and hasAuthority('like:comment')")
    @DeleteMapping("/replies/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlikeReply(@PathVariable("id") Long id) {
        api.likeReply(id, false);
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @PutMapping("/replies/{id}/reaction")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reactToReply(@PathVariable("id") Long id, @Validated @RequestBody NewReaction reaction) {
        api.reactToReply(id, reaction.kind());
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @DeleteMapping("/replies/{id}/reaction")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void takeBackReplyReaction(@PathVariable("id") Long id) {
        api.reactToReply(id, null);
    }

    // —— 搜索、话题
    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/search")
    public Open.Page<?> search(@RequestParam("q") String q, @RequestParam(name = "type", defaultValue = "posts") String type,
                               @RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.search(q, type, page(page), size(size));
    }

    /** 不写 q 就是最近热门的 */
    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/topics")
    public List<Open.Topic> topics(@RequestParam(name = "q", defaultValue = "") String q, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.topics(q, Math.min(size(size), 20));
    }

    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/topics/following")
    public List<Open.Topic> followedTopics() {
        return api.followedTopics();
    }

    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/topics/{name}/posts")
    public Open.Page<Open.PostItem> topicPosts(@PathVariable("name") String name, @RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.topicPosts(name, page(page), size(size));
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @PutMapping("/topics/{name}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void followTopic(@PathVariable("name") String name) {
        api.followTopic(name, true);
    }

    @PreAuthorize("hasAuthority('scope:react')")
    @DeleteMapping("/topics/{name}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfollowTopic(@PathVariable("name") String name) {
        api.followTopic(name, false);
    }

    // —— 好友、私信
    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/friends")
    public Open.Page<Open.Friend> friends(@RequestParam(name = "q", defaultValue = "") String q, @RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.friends(q, page(page), size(size));
    }

    /** 关注了我，我关注回去就是好友的人 */
    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/friends/waiting")
    public Open.Page<Open.Friend> waiting(@RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.waiting(page(page), size(size));
    }

    @PreAuthorize("hasAuthority('scope:read')")
    @GetMapping("/friends/activity")
    public List<Open.Activity> activity(@RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.activity(page(page), size(size));
    }

    @PreAuthorize("hasAuthority('scope:message') and hasAuthority('chat:sessions:own')")
    @GetMapping("/conversations")
    public Open.Page<Open.Conversation> conversations(@RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.conversations(page(page), size(size));
    }

    /** 看了不算读过，要标为已读用下面那个 */
    @PreAuthorize("hasAuthority('scope:message') and hasAuthority('chat:session-message:own')")
    @GetMapping("/conversations/{userId}/messages")
    public Open.Messages messages(@PathVariable("userId") Long userId, @RequestParam(name = "before", required = false) Long before, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.messages(userId, before, size(size));
    }

    @PreAuthorize("hasAuthority('scope:message') and hasAuthority('chat:session-message:own')")
    @PutMapping("/conversations/{userId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readMessages(@PathVariable("userId") Long userId) {
        api.readMessages(userId);
    }

    @PreAuthorize("hasAuthority('scope:message') and hasAuthority('chat:session-init:own')")
    @PostMapping("/conversations/{userId}/messages")
    public ResponseEntity<Open.Message> send(@PathVariable("userId") Long userId, @Validated @RequestBody NewMessage message, @RequestHeader(name = ONCE, required = false) String key) {
        return created(repeats.run(key, "message " + userId, message, Open.Message.class, () -> api.send(userId, message.content())));
    }

    // —— 文件
    @PreAuthorize("hasAuthority('scope:upload')")
    @PostMapping(value = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Open.File upload(@RequestParam("file") MultipartFile file) throws IOException {
        return api.upload(file);
    }

    @PreAuthorize("hasAuthority('scope:upload')")
    @PostMapping("/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public Open.Upload startUpload(@Validated @RequestBody NewUpload upload) {
        return api.startUpload(upload);
    }

    /** 请求的内容就是从 offset 开始的那一块 */
    @PreAuthorize("hasAuthority('scope:upload')")
    @PutMapping(value = "/uploads/{key}", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public Open.Upload receive(@PathVariable("key") String key, @RequestParam("offset") long offset, HttpServletRequest request) throws IOException {
        return api.receive(key, offset, request.getInputStream());
    }

    // —— 通知
    @PreAuthorize("hasAuthority('scope:notify') and hasAuthority('notification:all:own')")
    @GetMapping("/notifications")
    public Open.Page<Open.Notice> notices(@RequestParam(name = "unread", defaultValue = "false") boolean unread, @RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "size", defaultValue = "20") int size) {
        return api.notices(unread, page(page), size(size));
    }

    @PreAuthorize("hasAuthority('scope:notify') and hasAuthority('notification:mark-read-system:own')")
    @PutMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readNotice(@PathVariable("id") Long id) {
        api.readNotice(id);
    }

    @PreAuthorize("hasAuthority('scope:notify') and hasAuthority('notification:mark-read-all:own')")
    @PutMapping("/notifications/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAllNotices() {
        api.readAllNotices();
    }
}
