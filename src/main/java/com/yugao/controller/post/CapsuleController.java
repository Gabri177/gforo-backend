package com.yugao.controller.post;

import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.post.Capsules;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 自己埋的时间胶囊。埋的时候走发帖的接口，带上 openTime 就行。 */
@RestController
@RequestMapping("/capsule")
@RequiredArgsConstructor
public class CapsuleController {

    private final Capsules capsules;

    @GetMapping
    public ResponseEntity<ResultFormat> mine() {
        return ResultResponse.success(capsules.of(SecurityUtils.mustGetLoginUserId()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResultFormat> content(@PathVariable Long id) {
        return ResultResponse.success(capsules.content(id, SecurityUtils.mustGetLoginUserId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResultFormat> discard(@PathVariable Long id) {
        capsules.discard(id, SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(null);
    }
}
