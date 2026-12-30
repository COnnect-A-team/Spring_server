package com.c0nnect.nutripick.domain.user.controller;

import com.c0nnect.nutripick.domain.user.dto.request.ChangeNameRequest;
import com.c0nnect.nutripick.domain.user.dto.request.SaveOnboardingRequest;
import com.c0nnect.nutripick.domain.user.dto.response.NameResponse;
import com.c0nnect.nutripick.domain.user.dto.response.OnboardingResponse;
import com.c0nnect.nutripick.domain.user.dto.response.UserResponse;
import com.c0nnect.nutripick.domain.user.service.UserService;
import com.c0nnect.nutripick.global.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class CurrentUserController {
    private final UserService userService;

    @GetMapping
    public UserResponse me(@CurrentUserId Long userId) {
        return userService.getAccount(userId);
    }

    @PatchMapping("/name")
    public NameResponse changeName(@CurrentUserId @Parameter(hidden = true) Long userId, @Valid @RequestBody ChangeNameRequest request) {
        return userService.changeName(userId, request.name());
    }

    @GetMapping("/onboarding")
    public OnboardingResponse getOnboarding(@CurrentUserId @Parameter(hidden = true) Long userId) {
        return userService.getOnboarding(userId);
    }

    @PutMapping("/onboarding")
    public OnboardingResponse saveOnboarding(
            @CurrentUserId @Parameter(hidden = true) Long userId, @Valid @RequestBody SaveOnboardingRequest request) {
        return userService.saveOnboarding(userId, request);
    }
}
