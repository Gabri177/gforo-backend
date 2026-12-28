package com.yugao.controller.extra;

import com.yugao.dto.watching.WatchingDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.comment.ShortReplyMapper;
import com.yugao.mapper.comment.ShortReplyMapper.ShortReply;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.treasure.Treasures;
import com.yugao.service.business.watching.Watching;
import com.yugao.service.business.year.YearReports;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.limiter.VisitorAddress;
import com.yugao.util.db.DeadlockRetry;
import com.yugao.util.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

/** 帖子页里的小玩意儿：弹幕、金砖、几个人在看；还有年度报告。 */
@RestController
@RequiredArgsConstructor
public class ExtrasController {

    private static final int SHORT_REPLIES = 60;

    private final ShortReplyMapper shortReplies;
    private final DiscussPostService posts;
    private final Anonymity anonymity;
    private final Treasures treasures;
    private final Watching watching;
    private final VisitorAddress addresses;
    private final YearReports years;

    /** 新的在前。匿名板块里不说是谁写的。 */
    @GetMapping("/comment/short/{postId}")
    public ResponseEntity<ResultFormat> shortReplies(@PathVariable("postId") Long postId, @RequestParam(name = "after", defaultValue = "0") Long after) {
        if (posts.getDiscussPostById(postId) == null)
            throw new BusinessException(ResultCodeEnum.POST_NOT_FOUND);
        List<ShortReply> found = shortReplies.recent(postId, after, SHORT_REPLIES);
        boolean hidden = !found.isEmpty() && anonymity.hides(postId);
        return ResultResponse.success(hidden ? found.stream().map(reply -> new ShortReply(reply.id(), null, reply.content())).toList() : found);
    }

    @GetMapping("/treasure")
    public ResponseEntity<ResultFormat> treasuresToday() {
        return ResultResponse.success(treasures.today());
    }

    @GetMapping("/treasure/{postId}")
    public ResponseEntity<ResultFormat> peek(@PathVariable("postId") Long postId) {
        return ResultResponse.success(treasures.peek(postId, SecurityUtils.mustGetLoginUserId()));
    }

    @PostMapping("/treasure/{postId}")
    public ResponseEntity<ResultFormat> claim(@PathVariable("postId") Long postId) {
        Long me = SecurityUtils.mustGetLoginUserId();
        return ResultResponse.success(DeadlockRetry.call(() -> treasures.claim(postId, me)));
    }

    /** 只收自己的网站服务器发来的，外面来的当作没有这个接口。 */
    @PutMapping("/watching")
    public ResponseEntity<ResultFormat> watching(@Validated @RequestBody WatchingDTO dto, HttpServletRequest request) {
        if (!addresses.ours(request))
            throw new BusinessException(ResultCodeEnum.USER_NOT_AUTHORIZED);
        return ResultResponse.success(watching.sync(dto.getSite(), dto.getPosts().stream()
                .collect(Collectors.toMap(WatchingDTO.Post::id, post -> new Watching.Here(post.watching(), post.typing()), (one, other) -> one))));
    }

    @GetMapping("/year")
    public ResponseEntity<ResultFormat> years() {
        return ResultResponse.success(years.years(SecurityUtils.mustGetLoginUserId()));
    }

    @GetMapping("/year/{year}")
    public ResponseEntity<ResultFormat> year(@PathVariable("year") Integer year) {
        return ResultResponse.success(years.report(SecurityUtils.mustGetLoginUserId(), year));
    }
}
