package com.c0nnect.nutripick.domain.auth.service;

import com.c0nnect.nutripick.domain.auth.dto.response.LoginResponse;
import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore;
import com.c0nnect.nutripick.domain.user.dto.response.UserResponse;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import com.c0nnect.nutripick.global.security.AccessTokenIssuer;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LoginSessionIssuer {
    private final AccessTokenIssuer accessTokens;
    private final RefreshTokenStore refreshTokens;

    public LoginResponse issue(User user) {
        if (!user.isEmailVerified()) {
            throw new CustomException(ErrorCode.FORBIDDEN, Map.of("reason", "EMAIL_VERIFICATION_REQUIRED"));
        }
        return new LoginResponse(accessTokens.issue(user.getId()), refreshTokens.issue(user.getId()),
                AccessTokenIssuer.LIFETIME.toSeconds(), UserResponse.from(user));
    }
}
