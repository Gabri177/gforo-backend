package com.yugao.controller.connect;

import com.yugao.enums.TokenScopeEnum;
import com.yugao.service.business.connect.SiteAddress;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 告诉 agent 去哪里登录、怎么登录（RFC 9728、RFC 8414）。只给它一个网址，剩下的它自己从这里找到。 */
@RestController
@RequestMapping("/.well-known")
@RequiredArgsConstructor
public class ConnectMetadataController {

    private static final List<String> SCOPES = Arrays.stream(TokenScopeEnum.values()).map(TokenScopeEnum::code).toList();

    private final SiteAddress site;

    @GetMapping({"/oauth-protected-resource", "/oauth-protected-resource/mcp"})
    public ResponseEntity<Map<String, Object>> resource(HttpServletRequest request) {
        String here = site.of(request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resource", here + (request.getRequestURI().endsWith("/mcp") ? "/mcp" : ""));
        body.put("resource_name", "GForo");
        body.put("authorization_servers", List.of(here));
        body.put("scopes_supported", SCOPES);
        body.put("bearer_methods_supported", List.of("header"));
        body.put("resource_documentation", here + "/developers");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @GetMapping("/oauth-authorization-server")
    public ResponseEntity<Map<String, Object>> server(HttpServletRequest request) {
        String here = site.of(request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("issuer", here);
        body.put("authorization_endpoint", here + "/oauth/authorize");
        body.put("token_endpoint", here + "/oauth/token");
        body.put("registration_endpoint", here + "/oauth/register");
        body.put("revocation_endpoint", here + "/oauth/revoke");
        body.put("device_authorization_endpoint", here + "/oauth/device");
        body.put("scopes_supported", SCOPES);
        body.put("response_types_supported", List.of("code"));
        body.put("response_modes_supported", List.of("query"));
        body.put("grant_types_supported", List.of("authorization_code", "refresh_token", "urn:ietf:params:oauth:grant-type:device_code"));
        body.put("token_endpoint_auth_methods_supported", List.of("none"));
        body.put("revocation_endpoint_auth_methods_supported", List.of("none"));
        body.put("code_challenge_methods_supported", List.of("S256"));
        body.put("client_id_metadata_document_supported", true);
        body.put("authorization_response_iss_parameter_supported", true);
        body.put("service_documentation", here + "/developers");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
