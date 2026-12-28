package com.yugao.controller.chat;

import com.yugao.result.ResultFormat;
import com.yugao.result.ResultResponse;
import com.yugao.service.business.chat.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PreAuthorize("hasAnyAuthority('chat:sessions:own')")
    @GetMapping("/sessions")
    public ResponseEntity<ResultFormat> getMyChatSessions(){
        return ResultResponse.success(chatService.getUserSessions());
    }

    @PreAuthorize("hasAnyAuthority('chat:session-message:own')")
    @GetMapping("/session/{sessionId}")
    public ResponseEntity<ResultFormat> getChatSession(
            @PathVariable Long sessionId,
            @RequestParam(required = false) Long after,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false, defaultValue = "50") Integer limit
    ) {
        return ResultResponse.success(chatService.getMessagesForSession(sessionId, after, before, limit));
    }

    @PreAuthorize("hasAnyAuthority('chat:user-search:own', 'chat:sessions:own')")
    @GetMapping("/users")
    public ResponseEntity<ResultFormat> searchUsers(
            @RequestParam String keyword,
            @RequestParam(required = false, defaultValue = "8") Integer limit
    ) {
        return ResultResponse.success(chatService.searchUsers(keyword, limit));
    }

    @PreAuthorize("hasAnyAuthority('chat:session-search:own', 'chat:sessions:own')")
    @GetMapping("/search")
    public ResponseEntity<ResultFormat> searchSessions(
            @RequestParam String keyword,
            @RequestParam(required = false, defaultValue = "8") Integer limit
    ) {
        return ResultResponse.success(chatService.searchSessions(keyword, limit));
    }

    @PreAuthorize("hasAnyAuthority('chat:session-init:own')")
    @PostMapping("/init/{targetUserId}")
    public ResponseEntity<ResultFormat> initSession(
            @PathVariable Long targetUserId
    ) {
        chatService.initSession(targetUserId);
        return ResultResponse.success(null);
    }

    @PreAuthorize("hasAnyAuthority('chat:session-delete:own')")
    @DeleteMapping("/session/{sessionId}")
    public ResponseEntity<ResultFormat> deleteSession(
            @PathVariable Long sessionId
    ) {

        chatService.deleteSession(sessionId);
        return ResultResponse.success(null);
    }
}
