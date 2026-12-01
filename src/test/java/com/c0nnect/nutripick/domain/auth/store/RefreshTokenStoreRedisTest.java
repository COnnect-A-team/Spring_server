package com.c0nnect.nutripick.domain.auth.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore.Credentials;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

@EnabledIfEnvironmentVariable(named = "NUTRIPICK_TEST_REDIS_PORT", matches = "[0-9]+")
class RefreshTokenStoreRedisTest {
    private static final String KEY_PREFIX = "auth:refresh-token:";
    private static final DefaultRedisScript<Long> EXPIRY_TIME =
            new DefaultRedisScript<>("return redis.call('PEXPIRETIME', KEYS[1])", Long.class);

    private LettuceConnectionFactory connection;
    private StringRedisTemplate redis;
    private RefreshTokenStore store;

    @BeforeEach
    void connect() {
        int port = Integer.parseInt(System.getenv("NUTRIPICK_TEST_REDIS_PORT"));
        connection = new LettuceConnectionFactory("127.0.0.1", port);
        connection.afterPropertiesSet();
        redis = new StringRedisTemplate(connection);
        store = new RefreshTokenStore(redis, mock(UserRepository.class));
    }

    @AfterEach
    void disconnect() {
        connection.destroy();
    }

    @Test
    void concurrentRotationsHaveOneWinnerAndKeepTheOriginalExpiry() throws Exception {
        long owner = 42L;
        var session = new Credentials(owner, 3);
        String original = store.issue(owner, session.version());
        String originalKey = KEY_PREFIX + original;
        var successors = new ConcurrentLinkedQueue<String>();
        try {
            assertThat(redis.expire(originalKey, Duration.ofSeconds(60))).isTrue();
            Long deadline = redis.execute(EXPIRY_TIME, List.of(originalKey));
            assertThat(deadline).isPositive();

            var start = new CyclicBarrier(2);
            Callable<Void> rotate = () -> {
                start.await(5, TimeUnit.SECONDS);
                try {
                    successors.add(store.rotate(original, session));
                } catch (CustomException rejected) {
                    assertThat(rejected.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED);
                }
                return null;
            };
            try (var workers = Executors.newFixedThreadPool(2)) {
                var attempts = workers.invokeAll(List.of(rotate, rotate), 10, TimeUnit.SECONDS);
                for (var attempt : attempts) {
                    attempt.get();
                }
            }

            assertThat(successors).hasSize(1);
            String successor = successors.element();
            assertThat(store.sessionOf(successor)).isEqualTo(session);
            assertThat(redis.execute(EXPIRY_TIME, List.of(KEY_PREFIX + successor))).isEqualTo(deadline);
            assertThat(redis.hasKey(originalKey)).isFalse();
            assertThatThrownBy(() -> successors.add(store.rotate(original, session))).isInstanceOfSatisfying(
                    CustomException.class, error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        } finally {
            redis.delete(originalKey);
            successors.forEach(token -> redis.delete(KEY_PREFIX + token));
        }
    }

    @Test
    void rotatesExistingSessionsOnlyForTheirOwnerAndRejectsExpiredSessions() {
        long owner = 7L;
        var session = new Credentials(owner, 0);
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String original = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String key = KEY_PREFIX + original;
        redis.opsForValue().set(key, Long.toString(owner), Duration.ofMinutes(1));
        String replacement = null;
        try {
            assertThat(store.sessionOf(original)).isEqualTo(session);
            assertThatThrownBy(() -> store.rotate(original, new Credentials(owner + 1, 0)))
                    .isInstanceOfSatisfying(CustomException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
            replacement = store.rotate(original, session);
            assertThat(redis.expire(KEY_PREFIX + replacement, Duration.ZERO)).isTrue();
            String expired = replacement;
            assertThatThrownBy(() -> store.sessionOf(expired))
                    .isInstanceOfSatisfying(CustomException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        } finally {
            redis.delete(key);
            if (replacement != null) redis.delete(KEY_PREFIX + replacement);
        }
    }
}
