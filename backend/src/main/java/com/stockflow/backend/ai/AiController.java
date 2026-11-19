package com.stockflow.backend.ai;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/ai")
public class AiController {
    private final AiService service;

    public AiController(AiService service) {
        this.service = service;
    }

    @PostMapping("/chat")
    public AiChatResponse chat(@Valid @RequestBody AiChatRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.chat(Long.parseLong(jwt.getSubject()), request.conversationId(), request.message());
    }

    @DeleteMapping("/conversations/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String conversationId, @AuthenticationPrincipal Jwt jwt) {
        service.deleteConversation(Long.parseLong(jwt.getSubject()), conversationId);
    }
}
