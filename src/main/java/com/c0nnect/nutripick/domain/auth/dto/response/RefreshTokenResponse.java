package com.c0nnect.nutripick.domain.auth.dto.response;

public record RefreshTokenResponse(String accessToken, String refreshToken, long expiresIn) {}
