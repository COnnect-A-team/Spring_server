package com.c0nnect.nutripick.domain.auth.service.google;

import com.c0nnect.nutripick.domain.auth.dto.response.LoginResponse;
import com.c0nnect.nutripick.domain.auth.service.LoginSessionIssuer;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GoogleLoginService {
    private final GoogleIdTokenVerifier verifier;
    private final UserRepository users;
    private final LoginSessionIssuer sessions;

    public LoginResponse login(String idToken) {
        var identity = verifier.verify(idToken);
        User user = users.findByGoogleId(identity.subject()).orElseGet(() -> register(identity));
        return sessions.issue(user);
    }

    private User register(GoogleIdTokenVerifier.Identity identity) {
        if (users.existsByEmail(identity.email())) {
            return users.findByGoogleId(identity.subject()).orElseThrow(GoogleLoginService::emailInUse);
        }
        try {
            return users.saveAndFlush(User.createGoogle(identity.subject(), identity.email(), identity.name()));
        } catch (DataIntegrityViolationException conflict) {
            // The failed save has rolled back. Look up the winner of a concurrent registration.
            var existing = users.findByGoogleId(identity.subject());
            if (existing.isPresent()) {
                return existing.get();
            }
            if (users.existsByEmail(identity.email())) {
                throw emailInUse();
            }
            throw conflict;
        }
    }

    private static CustomException emailInUse() {
        return CustomException.forField(ErrorCode.DUPLICATE_RESOURCE, "email", "이미 가입된 이메일입니다.");
    }
}
