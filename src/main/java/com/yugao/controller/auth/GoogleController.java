package com.yugao.controller.auth;

import com.yugao.dto.auth.GoogleSignInDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.google.GoogleSignIn;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 用谷歌账号登录。/auth 下面的不用先登录，/user 下面的给已有的账号连上或断开谷歌。 */
@RestController
@RequiredArgsConstructor
public class GoogleController {

    private final GoogleSignIn google;

    @GetMapping("/auth/google")
    public ResponseEntity<ResultFormat> available() {
        return ResultResponse.success(Map.of("enabled", google.available()));
    }

    @PostMapping("/auth/google/start")
    public ResponseEntity<ResultFormat> start(@Validated @RequestBody GoogleSignInDTO.Start dto) {
        return ResultResponse.success(Map.of("url", google.start(dto, null)));
    }

    @PostMapping("/auth/google/finish")
    public ResponseEntity<ResultFormat> finish(@Validated @RequestBody GoogleSignInDTO.Finish dto) {
        return ResultResponse.success(google.finish(dto));
    }

    @PostMapping("/auth/google/join")
    public ResponseEntity<ResultFormat> join(@Validated @RequestBody GoogleSignInDTO.Join dto) {
        return ResultResponse.success(google.join(dto));
    }

    @PostMapping("/user/google/start")
    public ResponseEntity<ResultFormat> startLinking(@Validated @RequestBody GoogleSignInDTO.Start dto) {
        return ResultResponse.success(Map.of("url", google.start(dto, SecurityUtils.mustGetLoginUserId())));
    }

    @DeleteMapping("/user/google")
    public ResponseEntity<ResultFormat> unlink() {
        google.unlink(SecurityUtils.mustGetLoginUserId());
        return ResultResponse.success(null);
    }
}
