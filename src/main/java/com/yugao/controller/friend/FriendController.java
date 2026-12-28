package com.yugao.controller.friend;

import com.yugao.mapper.friend.FriendMapper.Privacy;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.friend.FriendService;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 好友：名单、等我关注回去的人、动态，和自己的两个选择。加好友就是互相关注，走 /follow。 */
@RestController
@RequestMapping("/friend")
@RequiredArgsConstructor
public class FriendController {

    private static final int ONLINE = 30;

    private final FriendService friends;

    private static Long me() {
        return SecurityUtils.mustGetLoginUserId();
    }

    private static int page(int page) {
        return Math.min(Math.max(page, 1), 100_000);
    }

    private static int size(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    @GetMapping
    public ResponseEntity<ResultFormat> friends(@RequestParam(name = "name", defaultValue = "") String name,
                                                @RequestParam(name = "currentPage", defaultValue = "1") int currentPage,
                                                @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return ResultResponse.success(friends.friends(me(), name, page(currentPage), size(pageSize)));
    }

    @GetMapping("/online")
    public ResponseEntity<ResultFormat> online() {
        return ResultResponse.success(friends.onlineFriends(me(), ONLINE));
    }

    /** 关注了我，我还没关注的人 */
    @GetMapping("/waiting")
    public ResponseEntity<ResultFormat> waiting(@RequestParam(name = "currentPage", defaultValue = "1") int currentPage,
                                                @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return ResultResponse.success(friends.waiting(me(), page(currentPage), size(pageSize)));
    }

    @GetMapping("/activity")
    public ResponseEntity<ResultFormat> activity(@RequestParam(name = "currentPage", defaultValue = "1") int currentPage,
                                                 @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return ResultResponse.success(friends.activity(me(), page(currentPage), size(pageSize)));
    }

    @GetMapping("/privacy")
    public ResponseEntity<ResultFormat> privacy() {
        return ResultResponse.success(friends.privacy(me()));
    }

    @PutMapping("/privacy")
    public ResponseEntity<ResultFormat> savePrivacy(@RequestBody Privacy privacy) {
        return ResultResponse.success(friends.savePrivacy(me(), privacy));
    }
}
