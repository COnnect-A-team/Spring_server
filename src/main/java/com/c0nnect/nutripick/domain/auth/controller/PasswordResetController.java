package com.c0nnect.nutripick.domain.auth.controller;

import com.c0nnect.nutripick.domain.auth.dto.request.ConfirmPasswordResetRequest;
import com.c0nnect.nutripick.domain.auth.dto.request.PasswordResetRequest;
import com.c0nnect.nutripick.domain.auth.dto.response.RequestPasswordResetResponse;
import com.c0nnect.nutripick.domain.auth.dto.response.ConfirmPasswordResetResponse;
import com.c0nnect.nutripick.domain.auth.service.reset.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/password-reset")
@RequiredArgsConstructor
public class PasswordResetController {
    private final PasswordResetService passwords;

    @PostMapping("/request")
    public RequestPasswordResetResponse request(@Valid @RequestBody PasswordResetRequest request, HttpServletRequest http) {
        passwords.request(request.email(), http.getRemoteAddr());
        return new RequestPasswordResetResponse(true);
    }

    @PostMapping("/confirm")
    public ConfirmPasswordResetResponse confirm(@Valid @RequestBody ConfirmPasswordResetRequest request) {
        passwords.confirm(request.email(), request.token(), request.newPassword());
        return new ConfirmPasswordResetResponse(true);
    }
}
