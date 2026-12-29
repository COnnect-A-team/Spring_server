package com.c0nnect.nutripick.domain.auth.service.verification;

import com.c0nnect.nutripick.domain.auth.dto.request.SignupRequest;
import com.c0nnect.nutripick.domain.auth.service.SignupService;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Testcontainers(disabledWithoutDocker = true)
class SignupRetryPostgreSqlRedisTest {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7").withExposedPorts(6379);

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", postgres::getDriverClassName);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired private SignupService signupService;
    @Autowired private UserRepository users;
    @Autowired private VerificationCodeStore codes;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void rolledBackSignupCanRetryWithTheSameTokenAndSuccessfulSignupCannotReuseIt() {
        String email = "retry-signup@example.test";
        SignupRequest request = request(email);
        jdbc.execute("alter table users add constraint signup_retry_check check (email <> 'retry-signup@example.test')");
        try {
            assertThatThrownBy(() -> signupService.signup(request))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(users.findByEmail(email)).isEmpty();
        } finally {
            jdbc.execute("alter table users drop constraint signup_retry_check");
        }

        assertThat(signupService.signup(request).emailVerified()).isTrue();
        assertThat(users.findByEmail(email)).isPresent();
        assertThatThrownBy(() -> signupService.signup(request))
                .isInstanceOfSatisfying(CustomException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE));
    }

    @Test
    void concurrentRequestsWithTheSameTokenCreateOnlyOneAccount() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        SignupRequest request = request(email);
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> signupAfterBarrier(start, request));
            var second = executor.submit(() -> signupAfterBarrier(start, request));
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(jdbc.queryForObject("select count(*) from users where email = ?", Long.class, email))
                .isEqualTo(1L);
    }

    private SignupRequest request(String email) {
        var delivery = codes.reserve(email);
        codes.activate(email, delivery);
        String proof = codes.exchange(email, delivery.code());
        return new SignupRequest(email, "test-pass123", "테스트", proof);
    }

    private boolean signupAfterBarrier(CyclicBarrier start, SignupRequest request) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            signupService.signup(request);
            return true;
        } catch (CustomException error) {
            assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE);
            return false;
        }
    }
}
