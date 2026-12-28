package com.yugao.controller.community;

import com.yugao.enums.AdminActionEnum;
import com.yugao.aspect.Logged;
import com.yugao.dto.board.SaveCategoriesDTO;
import com.yugao.dto.post.VoteDTO;
import com.yugao.dto.system.CommunitySettingDTO;
import com.yugao.dto.user.PushSubscriptionDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.board.BoardCategoryService;
import com.yugao.service.business.community.CommunitySettings;
import com.yugao.service.business.community.SocialService;
import com.yugao.service.business.community.TopicService;
import com.yugao.service.business.post.PollService;
import com.yugao.service.business.push.PushService;
import com.yugao.service.business.search.CommentSearchService;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

/** 收藏、关注、拉黑、投票、搜回复、推送、社区设置和板块分类。 */
@RestController
@RequiredArgsConstructor
public class CommunityController {

    private final SocialService social;
    private final PollService pollService;
    private final PushService pushService;
    private final CommunitySettings settings;
    private final BoardCategoryService categories;
    private final CommentSearchService commentSearch;
    private final TopicService topicService;

    private static ResponseEntity<ResultFormat> ok(Object data) {
        return ResultResponse.success(data);
    }

    private static Long me() {
        return SecurityUtils.mustGetLoginUserId();
    }

    private static int page(int page) {
        return Math.min(Math.max(page, 1), 100_000);
    }

    private static int size(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    // —— 收藏
    @PostMapping("/favorite/{postId}")
    public ResponseEntity<ResultFormat> favorite(@PathVariable("postId") Long postId, @RequestParam(defaultValue = "false") boolean onlyAuthor) {
        social.favorite(me(), postId, onlyAuthor);
        return ok(null);
    }

    @DeleteMapping("/favorite/{postId}")
    public ResponseEntity<ResultFormat> unfavorite(@PathVariable("postId") Long postId) {
        social.unfavorite(me(), postId);
        return ok(null);
    }

    @GetMapping("/favorite")
    public ResponseEntity<ResultFormat> favorites(@RequestParam(name = "currentPage", defaultValue = "1") int currentPage,
                                                  @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return ok(social.favorites(me(), page(currentPage), size(pageSize)));
    }

    // —— 关注
    @GetMapping("/follow/{userId}")
    public ResponseEntity<ResultFormat> followState(@PathVariable("userId") Long userId) {
        return ok(social.state(me(), userId));
    }

    @PostMapping("/follow/{userId}")
    public ResponseEntity<ResultFormat> follow(@PathVariable("userId") Long userId) {
        social.follow(me(), userId);
        return ok(null);
    }

    @DeleteMapping("/follow/{userId}")
    public ResponseEntity<ResultFormat> unfollow(@PathVariable("userId") Long userId) {
        social.unfollow(me(), userId);
        return ok(null);
    }

    @GetMapping("/follow/{userId}/{side}")
    public ResponseEntity<ResultFormat> people(@PathVariable("userId") Long userId, @PathVariable("side") String side,
                                               @RequestParam(name = "currentPage", defaultValue = "1") int currentPage,
                                               @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        me();
        return ok("followers".equals(side) ? social.followers(userId, page(currentPage), size(pageSize))
                : social.following(userId, page(currentPage), size(pageSize)));
    }

    @GetMapping("/post/following")
    public ResponseEntity<ResultFormat> followedPosts(@RequestParam(name = "onlyFriends", defaultValue = "false") boolean onlyFriends,
                                                      @RequestParam(name = "currentPage", defaultValue = "1") int currentPage,
                                                      @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return ok(social.followedPosts(me(), onlyFriends, page(currentPage), size(pageSize)));
    }

    // —— 拉黑
    @GetMapping("/block")
    public ResponseEntity<ResultFormat> blocked() {
        return ok(social.blocked(me()));
    }

    @GetMapping("/block/ids")
    public ResponseEntity<ResultFormat> blockedIds() {
        return ok(social.blockedIds(me()));
    }

    @PostMapping("/block/{userId}")
    public ResponseEntity<ResultFormat> block(@PathVariable("userId") Long userId) {
        social.block(me(), userId);
        return ok(null);
    }

    @DeleteMapping("/block/{userId}")
    public ResponseEntity<ResultFormat> unblock(@PathVariable("userId") Long userId) {
        social.unblock(me(), userId);
        return ok(null);
    }

    // —— 投票
    @PostMapping("/poll/{postId}/vote")
    public ResponseEntity<ResultFormat> vote(@PathVariable("postId") Long postId, @Validated @RequestBody VoteDTO dto) {
        Long me = me();
        return ok(DeadlockRetry.call(() -> pollService.vote(postId, me, dto.getOptionIds())));
    }

    // —— 搜回复
    @GetMapping("/comment/search")
    public ResponseEntity<ResultFormat> searchComments(@RequestParam("keyword") String keyword,
                                                       @RequestParam(name = "currentPage", defaultValue = "1") int currentPage,
                                                       @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return ok(commentSearch.search(keyword, page(currentPage), size(pageSize)));
    }

    // —— 话题
    @GetMapping("/topic")
    public ResponseEntity<ResultFormat> topics(@RequestParam(name = "q", defaultValue = "") String q,
                                               @RequestParam(name = "size", defaultValue = "8") int size) {
        return ok(topicService.find(q, Math.min(Math.max(size, 1), 20)));
    }

    /** 我有没有关注这个话题 */
    @GetMapping("/topic/follow")
    public ResponseEntity<ResultFormat> followsTopic(@RequestParam("name") String name) {
        return ok(topicService.follows(SecurityUtils.mustGetLoginUserId(), name));
    }

    @PostMapping("/topic/follow")
    public ResponseEntity<ResultFormat> followTopic(@RequestParam("name") String name) {
        topicService.follow(SecurityUtils.mustGetLoginUserId(), name, true);
        return ok(null);
    }

    @DeleteMapping("/topic/follow")
    public ResponseEntity<ResultFormat> unfollowTopic(@RequestParam("name") String name) {
        topicService.follow(SecurityUtils.mustGetLoginUserId(), name, false);
        return ok(null);
    }

    @GetMapping("/topic/info")
    public ResponseEntity<ResultFormat> topic(@RequestParam("name") String name) {
        return ok(topicService.get(name));
    }

    // —— 推送
    @GetMapping("/push/key")
    public ResponseEntity<ResultFormat> pushKey() {
        me();
        return ok(pushService.publicKey());
    }

    @PostMapping("/push/subscribe")
    public ResponseEntity<ResultFormat> subscribe(@Validated @RequestBody PushSubscriptionDTO dto) {
        pushService.subscribe(me(), dto);
        return ok(null);
    }

    @PostMapping("/push/unsubscribe")
    public ResponseEntity<ResultFormat> unsubscribe(@RequestBody Map<String, String> body) {
        pushService.unsubscribe(me(), body.getOrDefault("endpoint", ""));
        return ok(null);
    }

    // —— 社区规则、隐私说明和站长设置
    @GetMapping("/community/page/{name}")
    public ResponseEntity<ResultFormat> page(@PathVariable("name") String name) {
        return ok(settings.page(name));
    }

    @PreAuthorize("hasAuthority('community:manage:any')")
    @GetMapping("/admin/community")
    public ResponseEntity<ResultFormat> community() {
        return ok(settings.all());
    }

    @Logged(AdminActionEnum.COMMUNITY_SAVE)
    @PreAuthorize("hasAuthority('community:manage:any')")
    @PutMapping("/admin/community")
    public ResponseEntity<ResultFormat> updateCommunity(@Validated @RequestBody CommunitySettingDTO dto) {
        settings.update(dto, me());
        return ok(null);
    }

    // —— 板块分类
    @GetMapping("/board/category")
    public ResponseEntity<ResultFormat> categories() {
        return ok(categories.all());
    }

    @Logged(AdminActionEnum.BOARD_CATEGORY)
    @PreAuthorize("hasAuthority('board:update:any')")
    @PutMapping("/admin/board-category")
    public ResponseEntity<ResultFormat> saveCategories(@Validated @RequestBody SaveCategoriesDTO dto) {
        return ok(categories.save(dto.getItems()));
    }
}
