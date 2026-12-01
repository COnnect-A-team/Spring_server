package com.c0nnect.nutripick.domain.auth.service;

import com.c0nnect.nutripick.domain.auth.dto.response.RefreshTokenResponse;
import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import com.c0nnect.nutripick.global.security.AccessTokenIssuer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TokenRefreshService {
    private final RefreshTokenStore refreshTokens;
    private final UserRepository users;
    private final AccessTokenIssuer accessTokens;

    public RefreshTokenResponse refresh(String refreshToken) {
        long ownerId = refreshTokens.ownerOf(refreshToken);
        if (!users.existsByIdAndEmailVerifiedTrue(ownerId)) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }
        String accessToken = accessTokens.issue(ownerId);
        String nextRefreshToken = refreshTokens.rotate(refreshToken, ownerId);
        return new RefreshTokenResponse(accessToken, nextRefreshToken, AccessTokenIssuer.LIFETIME.toSeconds());
    }
}
