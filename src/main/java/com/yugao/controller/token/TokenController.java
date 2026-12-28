package com.yugao.controller.token;

import com.yugao.dto.token.NewTokenDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.util.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理自己的令牌。只有本人登录了才行，拿着令牌来的进不到这里，见 TokenAuthenticationFilter。 */
@RestController
@RequestMapping("/token")
@RequiredArgsConstructor
public class TokenController {

    private final AccessTokens tokens;

    @GetMapping
    public ResponseEntity<ResultFormat> mine() {
        return ResultResponse.success(tokens.of(SecurityUtils.mustGetLoginUserId()));
    }

    @PostMapping
    public ResponseEntity<ResultFormat> create(@Validated @RequestBody NewTokenDTO dto) {
        return ResultResponse.success(tokens.create(SecurityUtils.mustGetLoginUserId(), dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResultFormat> revoke(@PathVariable("id") Long id) {
        tokens.revoke(SecurityUtils.mustGetLoginUserId(), id);
        return ResultResponse.success(null);
    }
}
