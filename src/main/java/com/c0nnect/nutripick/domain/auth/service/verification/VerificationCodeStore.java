package com.c0nnect.nutripick.domain.auth.service.verification;

import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class VerificationCodeStore {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern SIGNUP_TOKEN_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Map<String, String> SIGNUP_PROOF_REQUIRED = Map.of("reason", "EMAIL_VERIFICATION_REQUIRED");
    private static final String CODE_TTL_SECONDS = "600";
    private static final String SIGNUP_TOKEN_TTL_SECONDS = "600";
    private static final String COOLDOWN_SECONDS = "60";
    private static final String REQUESTER_WINDOW_SECONDS = "600";
    private static final String MAX_ATTEMPTS = "5";

    private static final DefaultRedisScript<Long> CHECK_REQUESTER_LIMIT = new DefaultRedisScript<>("""
            local used = tonumber(redis.call('GET', KEYS[1]) or '0')
            if used >= tonumber(ARGV[1]) then return 0 end
            if redis.call('INCR', KEYS[1]) == 1 then redis.call('EXPIRE', KEYS[1], ARGV[2]) end
            return 1
            """, Long.class);

    // The previous code stays usable until the SMTP server accepts the replacement.
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[2]) == 1 then return 0 end
            if redis.call('HGET', KEYS[1], 'code') == ARGV[2] then return -1 end
            redis.call('SET', KEYS[2], ARGV[1], 'EX', ARGV[3])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> ACTIVATE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[2]) ~= ARGV[1] then return 0 end
            redis.call('HSET', KEYS[1], 'code', ARGV[2], 'attempts', 0)
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            redis.call('SET', KEYS[2], 'cooldown', 'EX', ARGV[4])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> CANCEL = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<String> EXCHANGE = new DefaultRedisScript<>("""
            local code = redis.call('HGET', KEYS[1], 'code')
            if not code then return 'expired' end
            if tonumber(redis.call('HGET', KEYS[1], 'attempts')) >= tonumber(ARGV[2]) then return 'invalid' end
            if code ~= ARGV[1] then
                redis.call('HINCRBY', KEYS[1], 'attempts', 1)
                return 'invalid'
            end
            if not redis.call('SET', KEYS[2], '1', 'EX', ARGV[3], 'NX') then return 'collision' end
            redis.call('DEL', KEYS[1])
            return 'ok'
            """, String.class);

    private static final DefaultRedisScript<Long> RESERVE_SIGNUP_TOKEN = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= '1' then return 0 end
            redis.call('SET', KEYS[1], ARGV[1], 'KEEPTTL')
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> FINISH_SIGNUP_TOKEN = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            if ARGV[2] == 'true' then return redis.call('DEL', KEYS[1]) end
            redis.call('SET', KEYS[1], '1', 'KEEPTTL')
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final SecretKey signingKey;

    record Delivery(String generation, String code) {}

    void checkRequesterLimit(String requesterAddress, int maxRequestsPerWindow) {
        long allowed = execute(CHECK_REQUESTER_LIMIT, List.of(requesterLimitKey(requesterAddress)),
                Integer.toString(maxRequestsPerWindow), REQUESTER_WINDOW_SECONDS);
        if (allowed == 0) throw new CustomException(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED);
    }

    String requesterLimitKey(String requesterAddress) {
        return "auth:email-verification:requester:" + digest("requester", requesterAddress);
    }

    Delivery reserve(String email) {
        String generation = UUID.randomUUID().toString();
        String prefix = keyPrefix(email);
        List<String> keys = List.of(prefix + "active", prefix + "delivery");
        while (true) {
            String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
            long result = execute(RESERVE, keys, generation, codeHash(email, code), COOLDOWN_SECONDS);
            if (result == 1) return new Delivery(generation, code);
            if (result == 0) throw new CustomException(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED);
        }
    }

    void activate(String email, Delivery delivery) {
        String prefix = keyPrefix(email);
        long result = execute(ACTIVATE, List.of(prefix + "active", prefix + "delivery"),
                delivery.generation(), codeHash(email, delivery.code()), CODE_TTL_SECONDS, COOLDOWN_SECONDS);
        if (result == 0) throw new CustomException(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED);
    }

    void cancel(String email, Delivery delivery) {
        redis.execute(CANCEL, List.of(keyPrefix(email) + "delivery"), delivery.generation());
    }

    String exchange(String email, String code) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String prefix = keyPrefix(email);
        String result = execute(EXCHANGE, List.of(prefix + "active", signupTokenKey(prefix, token)),
                codeHash(email, code), MAX_ATTEMPTS, SIGNUP_TOKEN_TTL_SECONDS);
        return switch (result) {
            case "ok" -> token;
            case "expired" -> throw new CustomException(ErrorCode.EMAIL_VERIFICATION_TOKEN_EXPIRED);
            case "invalid" -> throw CustomException.forField(
                    ErrorCode.INVALID_EMAIL_VERIFICATION_CODE,
                    "token",
                    ErrorCode.INVALID_EMAIL_VERIFICATION_CODE.getMessage()
            );
            default -> throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        };
    }

    String reserveSignupToken(String email, String token) {
        if (token == null || !SIGNUP_TOKEN_FORMAT.matcher(token).matches()) {
            throw new CustomException(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE, SIGNUP_PROOF_REQUIRED);
        }
        String reservation = UUID.randomUUID().toString();
        String key = signupTokenKey(keyPrefix(email), token);
        if (execute(RESERVE_SIGNUP_TOKEN, List.of(key), reservation) == 0) {
            throw new CustomException(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE, SIGNUP_PROOF_REQUIRED);
        }
        return reservation;
    }

    void finishSignupToken(String email, String token, String reservation, boolean committed) {
        execute(FINISH_SIGNUP_TOKEN, List.of(signupTokenKey(keyPrefix(email), token)),
                reservation, Boolean.toString(committed));
    }

    private <T> T execute(DefaultRedisScript<T> script, List<String> keys, String... arguments) {
        try {
            T result = redis.execute(script, keys, (Object[]) arguments);
            if (result == null) throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
            return result;
        } catch (DataAccessException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    // Only the digest is inside the Redis Cluster hash tag; email contents cannot change the slot.
    String keyPrefix(String email) {
        return "auth:email-verification:{" + digest("address", email) + "}:";
    }

    private String signupTokenKey(String prefix, String token) {
        return prefix + "signup:" + digest("signup", token);
    }

    private String codeHash(String email, String code) {
        return digest("code", email + '\0' + code);
    }

    private String digest(String purpose, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(signingKey);
            String input = "nutripick.email-verification." + purpose + '\0' + value;
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException misconfigured) {
            throw new IllegalStateException("Unable to authenticate email verification data", misconfigured);
        }
    }
}
