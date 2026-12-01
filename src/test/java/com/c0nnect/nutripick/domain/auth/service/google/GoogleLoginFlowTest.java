package com.c0nnect.nutripick.domain.auth.service.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.c0nnect.nutripick.domain.auth.dto.request.GoogleLoginRequest;
import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@Import(GoogleLoginFlowTest.LocalGoogleKeys.class)
class GoogleLoginFlowTest {
    private static final String CLIENT = "nutripick-test-client";
    private static final String ISSUER = "https://accounts.google.com";

    @TestConfiguration(proxyBeanMethods = false)
    static class LocalGoogleKeys {
        @Bean
        RSAKey testKey() throws Exception {
            return new RSAKeyGenerator(2048).generate();
        }

        @Bean
        @Primary
        GoogleIdTokenVerifier localVerifier(RSAKey key) throws Exception {
            return new GoogleIdTokenVerifier(CLIENT, NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build());
        }
    }

    @Autowired WebApplicationContext context;
    @Autowired JsonMapper json;
    @Autowired UserRepository users;
    @Autowired RSAKey key;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean RefreshTokenStore refreshTokens;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void signsInBySubjectAndUsesTheExistingAccessTokenContract() throws Exception {
        String subject = UUID.randomUUID().toString();
        String email = subject + "@gmail.com";
        when(refreshTokens.issue(anyLong())).thenReturn("test-refresh-token");
        String response = login(sign(claims(subject, email), key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").value("test-refresh-token"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.user.emailVerified").value(true))
                .andExpect(jsonPath("$.user.tutorialCompleted").value(false))
                .andReturn().getResponse().getContentAsString();
        var user = users.findByGoogleId(subject).orElseThrow();
        assertThat(user.getPasswordHash()).isNull();
        var accessToken = json.readTree(response).get("accessToken").asString();
        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(user.getId()));
        login(sign(claims(subject, "changed@example.com").issuer("accounts.google.com"), key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.id").value(user.getId()))
                .andExpect(jsonPath("$.user.email").value(email));
    }

    @Test
    void sameEmailDoesNotLinkExistingAccounts() throws Exception {
        String email = UUID.randomUUID() + "@gmail.com";
        User local = users.saveAndFlush(User.createLocal(email, "existing-hash", "local"));
        login(sign(claims("new-subject", email), key))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
                .andExpect(jsonPath("$.details.reason").value("EMAIL_ALREADY_IN_USE"))
                .andExpect(jsonPath("$.details.fieldErrors").doesNotExist());
        assertThat(users.findById(local.getId()).orElseThrow().getGoogleId()).isNull();
        assertThat(users.findByGoogleId("new-subject")).isEmpty();
        verifyNoInteractions(refreshTokens);
    }

    @ParameterizedTest
    @ValueSource(strings = {"example.com", "gmail.com.example.com", "notgmail.com"})
    void newExternalEmailRequiresIndependentMailboxVerification(String domain) throws Exception {
        String subject = UUID.randomUUID().toString();
        String email = subject + "@" + domain;
        login(sign(claims(subject, email), key)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.details.reason").value("GOOGLE_EMAIL_VERIFICATION_REQUIRED"));
        assertThat(users.findByEmail(email)).isEmpty();
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void workspaceRegistrationRequiresASignedNonblankHostedDomainAndVerifiedEmail() throws Exception {
        String subject = UUID.randomUUID().toString();
        String email = subject + "@example.com";
        login(sign(claims(subject, email).claim("hd", "  "), key)).andExpect(status().isForbidden());
        login(sign(claims(subject, email).claim("hd", "example.com").claim("email_verified", false), key))
                .andExpect(status().isUnauthorized());
        assertThat(users.findByGoogleId(subject)).isEmpty();
        login(sign(claims(subject, email).claim("hd", "example.com"), key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.emailVerified").value(true));
    }

    @Test
    void previouslyLinkedUnverifiedAccountCannotStartASession() throws Exception {
        String subject = UUID.randomUUID().toString();
        String email = subject + "@example.com";
        User account = users.saveAndFlush(User.createLocal(email, "legacy-hash", "기존 사용자"));
        jdbc.update("update users set google_id = ? where id = ?", subject, account.getId());

        login(sign(claims(subject, email), key)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.details.reason").value("EMAIL_VERIFICATION_REQUIRED"));
        assertThat(users.findById(account.getId()).orElseThrow().isEmailVerified()).isFalse();
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void refusesInvalidCredentialsBeforeIssuingASession() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        JWTClaimsSet.Builder valid = claims("subject", email);
        login(sign(valid, new RSAKeyGenerator(2048).generate())).andExpect(status().isUnauthorized());
        login(sign(claims("subject", email).issuer("https://other.example"), key)).andExpect(status().isUnauthorized());
        login(sign(claims("subject", email).audience("other-client"), key)).andExpect(status().isUnauthorized());
        login(sign(claims("subject", email).expirationTime(Date.from(Instant.now().minusSeconds(1))), key))
                .andExpect(status().isUnauthorized());
        login(sign(claims("subject", email).expirationTime(null), key)).andExpect(status().isUnauthorized());
        login(sign(claims("subject", email).claim("email_verified", false), key)).andExpect(status().isUnauthorized());
        login(sign(claims("", email), key)).andExpect(status().isUnauthorized());
        login("bad-token").andExpect(status().isUnauthorized());
        login("").andExpect(status().isBadRequest());
        assertThat(users.findByEmail(email)).isEmpty();
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void simultaneousFirstLoginsUseOneAccount() throws Exception {
        String subject = UUID.randomUUID().toString();
        String token = sign(claims(subject, subject + "@gmail.com"), key);
        var start = new CountDownLatch(1);
        Callable<Long> signIn = () -> {
            start.await();
            var response = login(token).andExpect(status().isOk()).andReturn().getResponse();
            return json.readTree(response.getContentAsString()).at("/user/id").asLong();
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(signIn);
            var second = threads.submit(signIn);
            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(second.get(10, TimeUnit.SECONDS));
        }
    }

    private JWTClaimsSet.Builder claims(String subject, String email) {
        return new JWTClaimsSet.Builder().issuer(ISSUER).audience(CLIENT).subject(subject)
                .expirationTime(Date.from(Instant.now().plusSeconds(300))).claim("email", email)
                .claim("email_verified", true).claim("name", "사용자");
    }

    private String sign(JWTClaimsSet.Builder claims, RSAKey signingKey) throws Exception {
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        jwt.sign(new RSASSASigner(signingKey));
        return jwt.serialize();
    }

    private ResultActions login(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/google").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new GoogleLoginRequest(token))));
    }
}
