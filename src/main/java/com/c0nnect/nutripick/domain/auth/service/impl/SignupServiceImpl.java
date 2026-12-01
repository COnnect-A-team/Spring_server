package com.c0nnect.nutripick.domain.auth.service.impl;

import com.c0nnect.nutripick.domain.auth.dto.request.SignupRequest;
import com.c0nnect.nutripick.domain.auth.dto.response.SignupResponse;
import com.c0nnect.nutripick.domain.auth.service.SignupService;
import com.c0nnect.nutripick.domain.auth.service.verification.EmailVerificationService;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class SignupServiceImpl implements SignupService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationService verification;
    private final TransactionTemplate transactions;

    @Override
    public SignupResponse signup(SignupRequest request) {
        verification.consumeSignupToken(request.email(), request.signupToken());
        try {
            return transactions.execute(status -> registerVerifiedUser(request));
        } catch (DataIntegrityViolationException exception) {
            // Check outside the rolled-back transaction if a concurrent registration won.
            if (userRepository.existsByEmail(request.email())) {
                throw duplicateEmail();
            }
            throw exception;
        }
    }

    private SignupResponse registerVerifiedUser(SignupRequest request) {
        List<User> accounts = userRepository.findForSignupByEmail(request.email());
        User user = accounts.isEmpty()
                ? User.createLocal(request.email(), passwordEncoder.encode(request.password()), request.name())
                : unfinishedLocalSignup(accounts, request.password());
        user.verifyEmail();
        userRepository.saveAndFlush(user);
        return new SignupResponse(user.getId(), user.getEmail(), true, false);
    }

    // Earlier versions inserted local accounts before email verification.
    private User unfinishedLocalSignup(List<User> accounts, String password) {
        User account = accounts.getFirst();
        if (accounts.size() != 1 || account.isEmailVerified() || account.getGoogleId() != null
                || account.getPasswordHash() == null || !passwordEncoder.matches(password, account.getPasswordHash())) {
            throw duplicateEmail();
        }
        return account;
    }

    private static CustomException duplicateEmail() {
        return new CustomException(ErrorCode.DUPLICATE_RESOURCE,
                Map.of("fieldErrors", List.of(Map.of("field", "email", "message", "이미 가입된 이메일입니다."))));
    }
}
