package com.c0nnect.nutripick.domain.auth.service.reset;

import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

@Repository
class PasswordResetTokens {
    private static final Logger log = LoggerFactory.getLogger(PasswordResetTokens.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration RESEND_INTERVAL = Duration.ofMinutes(1);
    private static final DefaultRedisScript<Long> LIMIT_REQUESTER = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 600) end
            return count
            """, Long.class);
    private static final DefaultRedisScript<Long> ACTIVATE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            if ARGV[2] == '' then redis.call('DEL', KEYS[2])
            else redis.call('SET', KEYS[2], ARGV[2], 'EX', 600) end
            return 1
            """, Long.class);

    private static final DefaultRedisScript<Long> REMOVE_IF_CURRENT = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final SecretKey key;
    private final int requesterLimit;

    PasswordResetTokens(StringRedisTemplate redis, SecretKey key,
                        @Value("${nutripick.mail.send-limit-per-10-minutes}") int requesterLimit) {
        if (requesterLimit < 1) throw new IllegalArgumentException("mail send limit must be positive");
        this.redis = redis;
        this.key = key;
        this.requesterLimit = requesterLimit;
    }

    String reserve(String email, String requester) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        try {
            Long count = redis.execute(LIMIT_REQUESTER, List.of("auth:password-reset:requester:" + digest("ip", requester)));
            if (count == null) throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
            if (count > requesterLimit) throw new CustomException(ErrorCode.RATE_LIMIT_EXCEEDED);
            Boolean reserved = redis.opsForValue().setIfAbsent(
                    prefix(email) + "delivery", digest("delivery", token), RESEND_INTERVAL);
            if (reserved == null) throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
            if (!reserved) throw new CustomException(ErrorCode.RATE_LIMIT_EXCEEDED);
            return token;
        } catch (DataAccessException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    void completeDelivery(String email, String token, String proof) {
        try {
            String prefix = prefix(email);
            Long result = redis.execute(ACTIVATE, List.of(prefix + "delivery", prefix + "active"),
                    digest("delivery", token), proof);
            if (!Long.valueOf(1).equals(result)) throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        } catch (DataAccessException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    String activeProof(String email, String token) {
        try {
            String stored = redis.opsForValue().get(prefix(email) + "active");
            if (stored == null || !stored.startsWith(digest("token", token) + ":")) throw invalidToken();
            return stored;
        } catch (DataAccessException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    void verifyCredentials(String proof, String token, long userId, String hash) {
        String expected = proofFor(token, userId, hash);
        if (!MessageDigest.isEqual(proof.getBytes(StandardCharsets.US_ASCII), expected.getBytes(StandardCharsets.US_ASCII))) {
            throw invalidToken();
        }
    }

    void removeUsedProof(String email, String proof) {
        try {
            redis.execute(REMOVE_IF_CURRENT, List.of(prefix(email) + "active"), proof);
        } catch (DataAccessException unavailable) {
            // The committed password hash already prevents reuse; Redis expiry handles cleanup.
            log.warn("사용한 비밀번호 재설정 토큰을 Redis에서 정리하지 못했습니다.");
        }
    }

    static CustomException invalidToken() {
        return new CustomException(ErrorCode.PASSWORD_RESET_TOKEN_EXPIRED);
    }

    String prefix(String email) {
        return "auth:password-reset:{" + digest("email", email) + "}:";
    }

    String proofFor(String token, long userId, String passwordHash) {
        return digest("token", token) + ":" + digest("proof", userId + ":" + passwordHash + ":" + token);
    }

    private String digest(String purpose, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(
                    ("nutripick.password-reset." + purpose + '\0' + value).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException invalidKey) {
            throw new IllegalStateException("Unable to authenticate password reset data", invalidKey);
        }
    }
}
