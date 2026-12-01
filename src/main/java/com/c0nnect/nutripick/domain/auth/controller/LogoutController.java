package com.c0nnect.nutripick.domain.auth.controller;

import com.c0nnect.nutripick.domain.auth.dto.request.RefreshTokenRequest;
import com.c0nnect.nutripick.domain.auth.dto.response.LogoutResponse;
import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore;
import com.c0nnect.nutripick.global.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class LogoutController {
    private final RefreshTokenStore refreshTokens;

    @PostMapping("/api/v1/auth/logout")
    public LogoutResponse logout(@Parameter(hidden = true) @CurrentUserId long userId,
                                 @Valid @RequestBody RefreshTokenRequest request) {
        refreshTokens.revoke(request.refreshToken(), userId);
        return new LogoutResponse(true);
    }
}
