package com.embedlock.ask;

import com.embedlock.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ask")
public class AskController {
    private final AskService askService;

    public AskController(AskService askService) {
        this.askService = askService;
    }

    @PostMapping
    public AskService.AskResponse ask(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody AskRequest request) {
        return askService.ask(user, request.question().trim());
    }

    public record AskRequest(@NotBlank @Size(max = 4000) String question) {}
}
