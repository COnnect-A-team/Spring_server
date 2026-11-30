package com.c0nnect.nutripick.domain.auth.service.reset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"nutripick.mail.from=reset@example.test", "nutripick.mail.send-limit-per-10-minutes=3",
        "spring.data.redis.port=${NUTRIPICK_TEST_REDIS_PORT:6379}"})
@EnabledIfEnvironmentVariable(named = "NUTRIPICK_TEST_REDIS_PORT", matches = "[0-9]+")
class PasswordResetIntegrationTest {
    private static final String OLD = "original123";
    private static final String NEW = "updated123";
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final String email = uniqueEmail();
    private final String peer = UUID.randomUUID().toString();
    @Autowired private UserRepository users;
    @Autowired private PasswordEncoder passwords;
    @Autowired private PasswordResetTokens tokens;
    @Autowired private PasswordResetService service;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StringRedisTemplate redis;
    @Autowired private JsonMapper json;
    @Autowired private WebApplicationContext context;
    @MockitoBean private JavaMailSender smtp;
    private MockMvc http;

    @BeforeEach
    void setUp() {
        http = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void concurrentRedemptionChangesPasswordOnceAndDeletesTheDigestAfterCommit() throws Exception {
        insertLocalAccount();
        String token = receiveToken();
        String active = tokens.prefix(email) + "active";
        assertThat(redis.getExpire(active)).isBetween(590L, 600L);
        assertThat(redis.opsForValue().get(active)).doesNotContain(token, email);
        confirm(uniqueEmail(), token, NEW).andExpect(status().isGone());
        confirm(email, token, "short").andExpect(status().isBadRequest());

        var barrier = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> concurrentConfirm(token, barrier));
            var second = workers.submit(() -> concurrentConfirm(token, barrier));
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 410);
        }
        assertThat(redis.hasKey(active)).isFalse();
        String hash = users.findByEmail(email).orElseThrow().getPasswordHash();
        assertThat(passwords.matches(NEW, hash)).isTrue();
        login(OLD).andExpect(status().isUnauthorized());
        login(NEW).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isString());
        confirm(email, token, NEW).andExpect(status().isGone());
    }

    @Test
    void unknownAndGoogleOrUnverifiedAccountsReceiveOnlyInformationWithTheSamePublicResponse() throws Exception {
        User unverified = User.createLocal(uniqueEmail(), passwords.encode(OLD), "미인증");
        User google = User.createLocal(uniqueEmail(), null, "구글");
        google.verifyEmail();
        users.saveAllAndFlush(List.of(unverified, google));
        jdbc.update("update users set google_id = ? where id = ?", UUID.randomUUID().toString(), google.getId());
        for (String address : List.of(email, google.getEmail(), unverified.getEmail())) {
            request(address, peer).andExpect(status().isOk()).andExpect(jsonPath("$.sent").value(true));
            assertThat(mailText()).doesNotContainPattern(TOKEN);
            clearInvocations(smtp);
            assertThat(redis.hasKey(tokens.prefix(address) + "active")).isFalse();
            request(address, UUID.randomUUID().toString()).andExpect(status().isTooManyRequests());
            confirm(address, "x".repeat(43), NEW).andExpect(status().isGone());
        }
        request(uniqueEmail(), peer).andExpect(status().isTooManyRequests());
    }

    @Test
    void replacementAndExpiryInvalidateEarlierTokens() throws Exception {
        insertLocalAccount();
        String first = receiveToken();
        redis.delete(tokens.prefix(email) + "delivery");
        String second = receiveToken();
        confirm(email, first, NEW).andExpect(status().isGone());
        redis.expire(tokens.prefix(email) + "active", Duration.ZERO);
        confirm(email, second, NEW).andExpect(status().isGone());
        login(OLD).andExpect(status().isOk());
    }

    @Test
    void deliveryFailurePreservesTheLastDeliveredProof() throws Exception {
        insertLocalAccount();
        String token = receiveToken();
        redis.delete(tokens.prefix(email) + "delivery");
        doThrow(new MailSendException("SMTP unavailable")).when(smtp).send(any(SimpleMailMessage.class));
        request(email, peer).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("EMAIL_SEND_FAILED"));
        request(uniqueEmail(), peer).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("EMAIL_SEND_FAILED"));
        confirm(email, token, NEW).andExpect(status().isOk()).andExpect(jsonPath("$.reset").value(true));
    }

    @Test
    void activeProofCannotChangeReplacementAccountsOrNewerCredentials() throws Exception {
        insertLocalAccount();
        String token = receiveToken();
        jdbc.update("update users set password_hash = ? where email = ?", passwords.encode("newer-secret"), email);
        confirm(email, token, NEW).andExpect(status().isGone());
        jdbc.update("delete from users where email = ?", email);
        confirm(email, token, NEW).andExpect(status().isNotFound());
        insertLocalAccount();
        confirm(email, token, NEW).andExpect(status().isGone());
    }

    @Test
    void databaseRollbackLeavesTheDeliveredTokenUsableForARetry() throws Exception {
        insertLocalAccount();
        String token = receiveToken();
        long id = users.findByEmail(email).orElseThrow().getId();
        String hash = users.findByEmail(email).orElseThrow().getPasswordHash();
        String constraint = "reset_rollback_" + id;
        jdbc.execute("alter table users add constraint " + constraint
                + " check (id <> " + id + " or password_hash = '" + hash + "')");
        try {
            assertThatThrownBy(() -> service.confirm(email, token, NEW))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbc.execute("alter table users drop constraint " + constraint);
        }
        confirm(email, token, NEW).andExpect(status().isOk());
    }

    private int concurrentConfirm(String token, CyclicBarrier barrier) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        return confirm(email, token, NEW).andReturn().getResponse().getStatus();
    }

    private String receiveToken() throws Exception {
        request(email, peer).andExpect(status().isOk()).andExpect(jsonPath("$.sent").value(true));
        var match = TOKEN.matcher(mailText());
        assertThat(match.find()).isTrue();
        clearInvocations(smtp);
        return match.group();
    }

    private String mailText() {
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(smtp).send(message.capture());
        return message.getValue().getText();
    }

    private void insertLocalAccount() {
        User user = User.createLocal(email, passwords.encode(OLD), "테스트");
        user.verifyEmail();
        users.saveAndFlush(user);
    }

    private ResultActions request(String address, String requester) throws Exception {
        return http.perform(post("/api/v1/auth/password-reset/request")
                .with(request -> { request.setRemoteAddr(requester); return request; })
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("email", address))));
    }

    private ResultActions confirm(String address, String token, String password) throws Exception {
        return http.perform(post("/api/v1/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("email", address, "token", token, "newPassword", password))));
    }

    private ResultActions login(String password) throws Exception {
        return http.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("email", email, "password", password))));
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }
}
