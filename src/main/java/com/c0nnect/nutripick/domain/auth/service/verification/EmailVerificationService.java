package com.c0nnect.nutripick.domain.auth.service.verification;

import com.c0nnect.nutripick.domain.auth.dto.response.ConfirmEmailVerificationResponse;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailVerificationService {
    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);
    private final VerificationCodeStore codes;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;
    private final int maxRequestsPerWindow;

    EmailVerificationService(VerificationCodeStore codes, ObjectProvider<JavaMailSender> mailSender,
                             @Value("${nutripick.mail.from:}") String from,
                             @Value("${nutripick.mail.send-limit-per-10-minutes}") int maxRequestsPerWindow) {
        if (maxRequestsPerWindow < 1) {
            throw new IllegalArgumentException("nutripick.mail.send-limit-per-10-minutes must be positive");
        }
        this.codes = codes;
        this.mailSender = mailSender;
        this.from = from;
        this.maxRequestsPerWindow = maxRequestsPerWindow;
    }

    public void send(String email, String requesterAddress) {
        String address = User.normalizeEmail(email);
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || from.isBlank()) {
            throw new CustomException(ErrorCode.EMAIL_SEND_FAILED);
        }

        codes.checkRequesterLimit(requesterAddress, maxRequestsPerWindow);
        VerificationCodeStore.Delivery delivery = codes.reserve(address);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(address);
        message.setSubject("NutriPick 이메일 인증번호");
        message.setText("이메일 인증번호는 " + delivery.code() + "입니다. 10분 이내에 입력해 주세요.");
        try {
            sender.send(message);
        } catch (MailException exception) {
            try {
                codes.cancel(address, delivery);
            } catch (DataAccessException unavailable) {
                log.warn("메일 발송 실패 후 Redis 발송 예약을 해제하지 못했습니다.");
            }
            throw new CustomException(ErrorCode.EMAIL_SEND_FAILED);
        }
        codes.activate(address, delivery);
    }

    public ConfirmEmailVerificationResponse confirm(String email, String code) {
        String address = User.normalizeEmail(email);
        String signupToken = codes.exchange(address, code);
        return new ConfirmEmailVerificationResponse(address, true, signupToken);
    }

    public String reserveSignupToken(String email, String signupToken) {
        return codes.reserveSignupToken(User.normalizeEmail(email), signupToken);
    }

    public void finishSignupToken(String email, String signupToken, String reservation, boolean committed) {
        try {
            codes.finishSignupToken(User.normalizeEmail(email), signupToken, reservation, committed);
        } catch (CustomException unavailable) {
            log.warn("회원가입 토큰 예약 상태를 정리하지 못했습니다.");
        }
    }
}
