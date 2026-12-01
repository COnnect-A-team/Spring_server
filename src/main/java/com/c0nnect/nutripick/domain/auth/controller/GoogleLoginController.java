package com.c0nnect.nutripick.domain.auth.controller;

import com.c0nnect.nutripick.domain.auth.dto.request.GoogleLoginRequest;
import com.c0nnect.nutripick.domain.auth.dto.response.LoginResponse;
import com.c0nnect.nutripick.domain.auth.service.google.GoogleLoginService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class GoogleLoginController {
    private final GoogleLoginService loginService;

    @PostMapping("/api/v1/auth/google")
    public LoginResponse login(@Valid @RequestBody GoogleLoginRequest request) {
        return loginService.login(request.idToken());
    }
}
