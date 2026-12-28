package com.yugao.controller.connect;

import com.yugao.dto.connect.ApproveDTO;
import com.yugao.dto.connect.AskDTO;
import com.yugao.dto.connect.ScopesDTO;
import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.security.LoginUser;
import com.yugao.service.business.connect.ConnectRequests;
import com.yugao.service.business.connect.Connections;
import com.yugao.service.business.connect.SiteAddress;
import com.yugao.service.limiter.VisitorAddress;
import com.yugao.util.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;

/** 本人在网页上做的：看是谁想连、点“连上”、管理自己的连接。拿着令牌来的进不到这里，见 TokenAuthenticationFilter。 */
@RestController
@RequestMapping("/connect")
@RequiredArgsConstructor
public class ConnectController {

    private final ConnectRequests requests;
    private final Connections connections;
    private final SiteAddress site;
    private final VisitorAddress visitors;

    /** 没登录也能看，但只说是命令行还是 agent。 */
    @GetMapping("/ask/{ask}")
    public ResponseEntity<ResultFormat> view(@PathVariable("ask") String ask, HttpServletRequest request) {
        LoginUser me = SecurityUtils.getLoginUser();
        return ResultResponse.success(requests.view(ask, me == null ? null : me.getId(), visitors.of(request)));
    }

    /** 返回接下来让浏览器去哪里，命令行的哪里都不用去。 */
    @PostMapping("/approve")
    public ResponseEntity<ResultFormat> approve(@Validated @RequestBody ApproveDTO dto, HttpServletRequest request) {
        return ResultResponse.success(Collections.singletonMap("to", requests.approve(SecurityUtils.mustGetLoginUserId(), dto, site.of(request))));
    }

    @PostMapping("/deny")
    public ResponseEntity<ResultFormat> deny(@Validated @RequestBody AskDTO dto) {
        requests.deny(SecurityUtils.mustGetLoginUserId(), dto.ask());
        return ResultResponse.success(null);
    }

    @GetMapping
    public ResponseEntity<ResultFormat> mine() {
        return ResultResponse.success(connections.of(SecurityUtils.mustGetLoginUserId()));
    }

    @PostMapping("/{id}/renew")
    public ResponseEntity<ResultFormat> renew(@PathVariable("id") Long id, HttpServletRequest request) {
        return ResultResponse.success(connections.renew(SecurityUtils.mustGetLoginUserId(), id, visitors.of(request)));
    }

    @PutMapping("/{id}/scopes")
    public ResponseEntity<ResultFormat> allow(@PathVariable("id") Long id, @Validated @RequestBody ScopesDTO dto) {
        return ResultResponse.success(connections.allow(SecurityUtils.mustGetLoginUserId(), id, dto.scopes()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResultFormat> disconnect(@PathVariable("id") Long id) {
        connections.disconnect(SecurityUtils.mustGetLoginUserId(), id);
        return ResultResponse.success(null);
    }
}
