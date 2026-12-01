package com.c0nnect.nutripick.domain.auth.service.reset;

import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PasswordResetService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final PasswordResetTokens tokens;
    private final ObjectProvider<JavaMailSender> mail;
    private final String from;

    PasswordResetService(UserRepository users, PasswordEncoder passwords, PasswordResetTokens tokens,
                         ObjectProvider<JavaMailSender> mail, @Value("${nutripick.mail.from:}") String from) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.mail = mail;
        this.from = from;
    }

    public void request(String email, String requester) {
        String address = User.normalizeEmail(email);
        JavaMailSender sender = mail.getIfAvailable();
        if (sender == null || from.isBlank()) throw new CustomException(ErrorCode.EMAIL_SEND_FAILED);

        String token = tokens.reserve(address, requester);
        var account = users.findByEmail(address).filter(User::canResetPassword);
        sendInstructions(sender, address, account.isPresent() ? token : null);
        String proof = account.map(user -> tokens.proofFor(token, user.getId(), user.getPasswordHash())).orElse("");
        tokens.completeDelivery(address, token, proof);
    }

    // SMTP failures and resend limits must have the same public behavior for all recipients.
    private void sendInstructions(JavaMailSender sender, String address, String token) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(address);
        message.setSubject("NutriPick 비밀번호 재설정 안내");
        message.setText(token != null
                ? "비밀번호 재설정 토큰은 " + token + "입니다. 10분 이내에 입력해 주세요. 직접 요청하지 않았다면 이 메일을 무시해 주세요."
                : "이 이메일로 재설정할 수 있는 NutriPick 자체 계정이 없습니다. 직접 요청하지 않았다면 이 메일을 무시해 주세요.");
        try {
            sender.send(message);
        } catch (MailException unavailable) {
            throw new CustomException(ErrorCode.EMAIL_SEND_FAILED);
        }
    }

    @Transactional
    public void confirm(String email, String token, String newPassword) {
        String address = User.normalizeEmail(email);
        // Most invalid requests can stop in Redis without acquiring a database row lock.
        tokens.activeProof(address, token);
        var accounts = users.findForSignupByEmail(address);
        // The active token may have changed while the account lock was held by another request.
        String proof = tokens.activeProof(address, token);
        if (accounts.size() != 1 || !accounts.getFirst().canResetPassword()) {
            throw new CustomException(ErrorCode.NOT_FOUND);
        }
        User user = accounts.getFirst();
        tokens.verifyCredentials(proof, token, user.getId(), user.getPasswordHash());
        user.resetPassword(passwords.encode(newPassword));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                tokens.removeUsedProof(address, proof);
            }
        });
    }
}
