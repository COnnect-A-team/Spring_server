package com.c0nnect.nutripick.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.c0nnect.nutripick.domain.auth.service.verification.EmailVerificationService;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
class SignupIntegrationTest {
    private static final String PASSWORD = "secret123";
    private static final String PROOF = "A".repeat(43);
    private static final String SECOND_PROOF = "B".repeat(42) + "A";
    private static final String RESERVATION = "reservation-id";
    private static final String INVALID_PROOF = "C".repeat(42) + "A";

    @Autowired private WebApplicationContext context;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JsonMapper json;
    @MockitoBean private EmailVerificationService verification;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(verification.reserveSignupToken(anyString(), eq(PROOF))).thenReturn(RESERVATION);
        doThrow(new CustomException(ErrorCode.INVALID_EMAIL_VERIFICATION_CODE,
                Map.of("reason", "EMAIL_VERIFICATION_REQUIRED")))
                .when(verification).reserveSignupToken(anyString(), eq(INVALID_PROOF));
    }

    @Test
    void signupWithProofCreatesAVerifiedAccountAndHashesThePassword() throws Exception {
        String email = "SignUp@example.com";
        ResultActions result = signup("SignUp@ExAmPlE.COM", PASSWORD, PROOF).andExpect(status().isCreated());
        verify(verification).reserveSignupToken("SignUp@ExAmPlE.COM", PROOF);
        verify(verification).finishSignupToken("SignUp@ExAmPlE.COM", PROOF, RESERVATION, true);

        User user = userRepository.findByEmail(email).orElseThrow();
        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
        result.andExpect(jsonPath("$", aMapWithSize(4)))
                .andExpect(jsonPath("$.userId").value(user.getId()))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.requiresEmailVerification").value(false));

        // The local part remains case-sensitive.
        signup("signup@example.com", PASSWORD, SECOND_PROOF).andExpect(status().isCreated());
        assertThat(userRepository.findByEmail("signup@example.com").orElseThrow().getId())
                .isNotEqualTo(user.getId());
    }

    @Test
    void accountExistenceIsDisclosedOnlyAfterValidProof() throws Exception {
        String existing = "verified@example.com";
        String unknown = "not-registered@example.com";
        insertAccount(existing, passwordEncoder.encode(PASSWORD), null, true);
        var original = accountRows(existing);

        for (String token : new String[]{null, INVALID_PROOF}) {
            String forExisting = signup(existing, PASSWORD, token).andExpect(status().isBadRequest())
                    .andReturn().getResponse().getContentAsString();
            ResultActions forUnknown = signup(unknown, PASSWORD, token).andExpect(status().isBadRequest());
            if (INVALID_PROOF.equals(token)) {
                forUnknown.andExpect(jsonPath("$.code").value("INVALID_EMAIL_VERIFICATION_CODE"))
                        .andExpect(jsonPath("$.details.reason").value("EMAIL_VERIFICATION_REQUIRED"));
            }
            assertThat(json.readTree(forUnknown.andReturn().getResponse().getContentAsString()))
                    .isEqualTo(json.readTree(forExisting));
            assertThat(accountRows(existing)).isEqualTo(original);
            assertThat(accountRows(unknown)).isEmpty();
        }

        signup(existing, PASSWORD, PROOF).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("email"));
        verify(verification).reserveSignupToken(existing, PROOF);
        assertThat(accountRows(existing)).isEqualTo(original);
    }

    @Test
    void twoAuthorizedRequestsCreateOnlyOneAccount() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> concurrentSignup(start, "simultaneous@Example.COM", PROOF));
            var second = executor.submit(() -> concurrentSignup(start, "simultaneous@EXAMPLE.com", SECOND_PROOF));
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }
        assertThat(accountRows("simultaneous@example.com")).hasSize(1);
    }

    @Test
    void failedDatabaseSaveReleasesReservationAndRetryCommits() throws Exception {
        String email = "retry-signup@example.com";
        jdbc.execute("alter table users add constraint signup_retry_check check (email <> 'retry-signup@example.com')");
        try {
            signup(email, PASSWORD, PROOF).andExpect(status().isInternalServerError());
            assertThat(accountRows(email)).isEmpty();
            verify(verification).finishSignupToken(email, PROOF, RESERVATION, false);
        } finally {
            jdbc.execute("alter table users drop constraint signup_retry_check");
        }

        signup(email, PASSWORD, PROOF).andExpect(status().isCreated());
        assertThat(accountRows(email)).hasSize(1);
        verify(verification).finishSignupToken(email, PROOF, RESERVATION, true);
    }

    @Test
    void legacyLocalUserCanFinishSignupWithProofAndTheOriginalPassword() throws Exception {
        String email = "Legacy_User@ExAmPle.com";
        insertAccount(email, passwordEncoder.encode(PASSWORD), null, false);
        Long originalId = userRepository.findByEmail(email).orElseThrow().getId();

        signup("Legacy_User@EXAMPLE.COM", PASSWORD, PROOF)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(originalId))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.requiresEmailVerification").value(false));
        User verified = userRepository.findById(originalId).orElseThrow();
        assertThat(verified.isEmailVerified()).isTrue();
        assertThat(passwordEncoder.matches(PASSWORD, verified.getPasswordHash())).isTrue();
        assertThat(accountRows(email)).hasSize(1);
    }

    @Test
    void validProofCannotReplaceUnusableOrAmbiguousLegacyCredentials() throws Exception {
        String hash = passwordEncoder.encode(PASSWORD);
        insertAccount("wrong-password@example.com", passwordEncoder.encode("older-password"), null, false);
        insertAccount("no-hash@example.com", null, null, false);
        insertAccount("google-linked@example.com", hash, "google-id-fixture", false);
        insertAccount("ambiguous@Example.com", hash, null, false);
        insertAccount("ambiguous@EXAMPLE.com", hash, null, false);

        for (String email : List.of("wrong-password@example.com", "no-hash@example.com",
                "google-linked@example.com", "ambiguous@example.com")) {
            var before = accountRows(email);
            signup(email, PASSWORD, PROOF).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
            assertThat(accountRows(email)).isEqualTo(before);
        }
    }

    private int concurrentSignup(CyclicBarrier start, String email, String token) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        ResultActions result = signup(email, PASSWORD, token);
        int status = result.andReturn().getResponse().getStatus();
        if (status == 409) {
            result.andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
                    .andExpect(jsonPath("$.details.fieldErrors[0].field").value("email"));
        }
        return status;
    }

    private void insertAccount(String email, String hash, String googleId, boolean verified) {
        jdbc.update("""
                insert into users (email, password_hash, google_id, name, email_verified, tutorial_completed, created_at, updated_at)
                values (?, ?, ?, 'legacy', ?, false, current_timestamp, current_timestamp)
                """, email, hash, googleId, verified);
    }

    private List<Map<String, Object>> accountRows(String email) {
        return jdbc.queryForList("""
                select id, email, password_hash, google_id, name, email_verified from users
                where lower(email) = lower(?) order by id
                """, email);
    }

    private ResultActions signup(String email, String password, String token) throws Exception {
        Map<String, String> body = new HashMap<>(Map.of("email", email, "password", password, "name", "테스트"));
        if (token != null) {
            body.put("signupToken", token);
        }
        return mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body)));
    }
}
