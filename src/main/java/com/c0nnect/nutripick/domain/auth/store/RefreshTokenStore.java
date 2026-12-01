package com.c0nnect.nutripick.domain.auth.store;

import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RefreshTokenStore {
    private static final Duration LIFETIME = Duration.ofDays(14);
    private static final String KEY_PREFIX = "auth:refresh-token:";
    private static final Pattern TOKEN_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final DefaultRedisScript<Long> REVOKE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            return redis.call('DEL', KEYS[1])
            """, Long.class);
    private static final DefaultRedisScript<Long> ROTATE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] or redis.call('PTTL', KEYS[1]) <= 0 then
                return 0
            end
            -- Renaming transfers the original expiry and consumes the old token in the same operation.
            if redis.call('RENAMENX', KEYS[1], KEYS[2]) == 0 then return -1 end
            return 1
            """, Long.class);
    private final SecureRandom random = new SecureRandom();
    private final StringRedisTemplate redis;
    private final UserRepository users;

    public record Credentials(long ownerId, long version) {
        String encode() {
            return version == 0 ? Long.toString(ownerId) : ownerId + ":" + version;
        }

        static Credentials decode(String value) {
            int separator = value.indexOf(':');
            if (separator < 0) {
                return new Credentials(Long.parseLong(value), 0);
            }
            return new Credentials(Long.parseLong(value.substring(0, separator)),
                    Long.parseLong(value.substring(separator + 1)));
        }
    }

    public String issue(long userId) {
        var user = users.findById(userId).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        return issue(userId, user.getSessionVersion());
    }

    public String issue(long userId, long version) {
        String token = generateToken();
        try {
            String value = new Credentials(userId, version).encode();
            Boolean stored = redis.opsForValue().setIfAbsent(KEY_PREFIX + token, value, LIFETIME);
            if (!Boolean.TRUE.equals(stored)) throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        } catch (DataAccessException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        return token;
    }

    public Credentials sessionOf(String token) {
        String key = keyFor(token);
        try {
            String owner = redis.opsForValue().get(key);
            if (owner == null) throw new CustomException(ErrorCode.UNAUTHORIZED);
            return Credentials.decode(owner);
        } catch (DataAccessException | NumberFormatException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    public void revoke(String token, long ownerId) {
        String key = keyFor(token);
        try {
            long version = users.findSessionVersionById(ownerId)
                    .orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
            Long deleted = redis.execute(REVOKE, List.of(key), new Credentials(ownerId, version).encode());
            if (Long.valueOf(0).equals(deleted)) throw new CustomException(ErrorCode.UNAUTHORIZED);
            if (!Long.valueOf(1).equals(deleted)) throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        } catch (DataAccessException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    public String rotate(String previousToken, Credentials session) {
        String nextToken = generateToken();
        try {
            Long result = redis.execute(ROTATE, List.of(KEY_PREFIX + previousToken, KEY_PREFIX + nextToken),
                    session.encode());
            if (Long.valueOf(0).equals(result)) throw new CustomException(ErrorCode.UNAUTHORIZED);
            if (!Long.valueOf(1).equals(result)) throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
            return nextToken;
        } catch (DataAccessException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    private String keyFor(String token) {
        if (token == null || !TOKEN_FORMAT.matcher(token).matches()) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }
        return KEY_PREFIX + token;
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
