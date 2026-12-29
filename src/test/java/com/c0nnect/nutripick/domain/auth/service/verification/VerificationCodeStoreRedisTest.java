package com.c0nnect.nutripick.domain.auth.service.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.crypto.KeyGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

@EnabledIfEnvironmentVariable(named = "NUTRIPICK_TEST_REDIS_PORT", matches = "[0-9]+")
class VerificationCodeStoreRedisTest {
    private final String email = "M{ember}+" + UUID.randomUUID() + "@example.test";
    private LettuceConnectionFactory connection;
    private StringRedisTemplate redis;
    private VerificationCodeStore store;
    private String prefix;

    @BeforeEach
    void setUp() throws Exception {
        int port = Integer.parseInt(System.getenv("NUTRIPICK_TEST_REDIS_PORT"));
        connection = new LettuceConnectionFactory("127.0.0.1", port);
        connection.afterPropertiesSet();
        redis = new StringRedisTemplate(connection);
        store = new VerificationCodeStore(redis, KeyGenerator.getInstance("HmacSHA256").generateKey());
        prefix = store.keyPrefix(email);
    }

    @AfterEach
    void cleanUp() {
        try {
            var keys = keysMatching(prefix + "*");
            if (!keys.isEmpty()) redis.delete(keys);
        } finally {
            connection.destroy();
        }
    }

    @Test
    void concurrentConfirmationsAndSignupsEachHaveOnlyOneWinner() throws Exception {
        var delivery = store.reserve(email);
        store.activate(email, delivery);
        assertThat(prefix).matches("auth:email-verification:\\{[0-9a-f]{64}}:");
        assertThat(redis.opsForHash().get(prefix + "active", "code")).isNotEqualTo(delivery.code());

        var proofs = race(() -> store.exchange(email, delivery.code()), ErrorCode.EMAIL_VERIFICATION_TOKEN_EXPIRED);
        assertThat(proofs).hasSize(1);
        String proof = proofs.getFirst();
        assertThat(proof).matches("[A-Za-z0-9_-]{43}");
        var signupKeys = keysMatching(prefix + "signup:*");
        assertThat(signupKeys).hasSize(1);
        String key = signupKeys.getFirst();
        assertThat(key + redis.opsForValue().get(key)).doesNotContain(proof);
        assertThat(redis.getExpire(key)).isBetween(590L, 600L);

        expectRejectedProof(email, null);
        expectRejectedProof(email, "malformed");
        expectRejectedProof(email.toLowerCase(Locale.ROOT), proof);
        var reservations = race(() -> store.reserveSignupToken(email, proof),
                ErrorCode.INVALID_EMAIL_VERIFICATION_CODE);
        assertThat(reservations).hasSize(1);
        expectRejectedProof(email, proof);
        store.finishSignupToken(email, proof, reservations.getFirst(), true);
        expectRejectedProof(email, proof);
    }

    @Test
    void rollbackReleasesOnlyItsOwnReservationWithoutExtendingExpiry() {
        var delivery = store.reserve(email);
        store.activate(email, delivery);
        String proof = store.exchange(email, delivery.code());
        String key = keysMatching(prefix + "signup:*").getFirst();
        redis.expire(key, Duration.ofSeconds(60));

        String first = store.reserveSignupToken(email, proof);
        expectRejectedProof(email, proof);
        store.finishSignupToken(email, proof, first, false);
        assertThat(redis.getExpire(key)).isBetween(1L, 60L);

        String second = store.reserveSignupToken(email, proof);
        store.finishSignupToken(email, proof, first, false);
        expectRejectedProof(email, proof);
        store.finishSignupToken(email, proof, first, true);
        expectRejectedProof(email, proof);
        store.finishSignupToken(email, proof, second, true);
        assertThat(redis.hasKey(key)).isFalse();
        expectRejectedProof(email, proof);
    }

    @Test
    void rollbackCannotReviveAnExpiredToken() {
        var delivery = store.reserve(email);
        store.activate(email, delivery);
        String proof = store.exchange(email, delivery.code());
        String key = keysMatching(prefix + "signup:*").getFirst();
        String reservation = store.reserveSignupToken(email, proof);
        redis.expire(key, Duration.ZERO);
        store.finishSignupToken(email, proof, reservation, false);
        assertThat(redis.hasKey(key)).isFalse();
        expectRejectedProof(email, proof);
    }

    @Test
    void wrongAttemptsAndFailedResendDoNotReleaseOrReplaceTheActiveCode() {
        var delivery = store.reserve(email);
        store.activate(email, delivery);
        assertThat(redis.getExpire(prefix + "active")).isBetween(590L, 600L);
        assertThat(redis.getExpire(prefix + "delivery")).isBetween(50L, 60L);
        expect(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED, () -> store.reserve(email));

        redis.delete(prefix + "delivery");
        var replacement = store.reserve(email);
        store.cancel(email, replacement);
        assertThat(redis.opsForHash().get(prefix + "active", "attempts")).isEqualTo("0");
        String wrong = delivery.code().equals("123456") ? "123457" : "123456";
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> store.exchange(email, wrong))
                    .isInstanceOfSatisfying(CustomException.class, failure -> {
                        assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE);
                        assertThat(failure.getDetails()).isEqualTo(Map.of("fieldErrors", List.of(Map.of(
                                "field", "token", "message", "이메일 인증번호가 올바르지 않습니다."
                        ))));
                    });
        }
        expect(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE, () -> store.exchange(email, delivery.code()));

        var next = store.reserve(email);
        store.activate(email, next);
        String proof = store.exchange(email, next.code());
        String signupKey = keysMatching(prefix + "signup:*").getFirst();
        redis.expire(signupKey, Duration.ZERO);
        expectRejectedProof(email, proof);
    }

    @Test
    void requesterLimitHasAnAtomicIndependentFixedWindow() throws Exception {
        String requester = "192.0.2.10";
        String otherRequester = "192.0.2.11";
        String key = store.requesterLimitKey(requester);
        String otherKey = store.requesterLimitKey(otherRequester);
        try {
            store.checkRequesterLimit(requester, 2);
            assertThat(key).doesNotContain(requester);
            assertThat(redis.getExpire(key)).isBetween(590L, 600L);
            assertThat(redis.expire(key, Duration.ofSeconds(60))).isTrue();

            var accepted = race(() -> {
                store.checkRequesterLimit(requester, 2);
                return true;
            }, ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED);
            assertThat(accepted).containsExactly(true);
            expect(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED, () -> store.checkRequesterLimit(requester, 2));
            assertThat(redis.getExpire(key)).isBetween(1L, 60L);

            store.checkRequesterLimit(otherRequester, 2);
            store.checkRequesterLimit(otherRequester, 2);
            assertThat(redis.getExpire(otherKey)).isBetween(590L, 600L);
            expect(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED, () -> store.checkRequesterLimit(otherRequester, 2));

            assertThat(redis.expire(key, Duration.ZERO)).isTrue();
            store.checkRequesterLimit(requester, 2);
            assertThat(redis.getExpire(key)).isBetween(590L, 600L);
            expect(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED, () -> store.checkRequesterLimit(otherRequester, 2));
        } finally {
            redis.delete(List.of(key, otherKey));
        }
    }

    private List<String> keysMatching(String pattern) {
        try (var keys = redis.scan(ScanOptions.scanOptions().match(pattern).build())) {
            var found = new ArrayList<String>();
            keys.forEachRemaining(found::add);
            return found;
        }
    }

    private <T> List<T> race(Callable<T> action, ErrorCode rejection) throws Exception {
        var start = new CyclicBarrier(2);
        Callable<T> attempt = () -> {
            start.await(5, TimeUnit.SECONDS);
            try {
                return action.call();
            } catch (CustomException error) {
                assertThat(error.getErrorCode()).isEqualTo(rejection);
                return null;
            }
        };
        try (var workers = Executors.newFixedThreadPool(2)) {
            var successes = new ArrayList<T>();
            for (var result : workers.invokeAll(List.of(attempt, attempt), 10, TimeUnit.SECONDS)) {
                T value = result.get();
                if (value != null) successes.add(value);
            }
            return successes;
        }
    }

    private void expect(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(CustomException.class,
                failure -> assertThat(failure.getErrorCode()).isEqualTo(code));
    }

    private void expectRejectedProof(String address, String proof) {
        assertThatThrownBy(() -> store.reserveSignupToken(address, proof)).isInstanceOfSatisfying(
                CustomException.class, failure -> {
                    assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE);
                    assertThat(failure.getDetails()).isEqualTo(Map.of("reason", "EMAIL_VERIFICATION_REQUIRED"));
                });
    }
}
