package com.c0nnect.nutripick.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.c0nnect.nutripick.domain.auth.dto.request.LoginRequest;
import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore;
import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore.Credentials;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
class LoginFlowTest {
    private static final String PASSWORD = "correct-password";
    private static final String ORIGINAL_REFRESH_TOKEN = "A".repeat(43);
    private static final String REPLACEMENT_REFRESH_TOKEN = "B".repeat(42) + "A";

    @Autowired WebApplicationContext context;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JsonMapper json;
    @MockitoBean
    RefreshTokenStore refreshTokens;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void loginAccessTokenReadsOnlyItsOwnerAndRefreshCannotAuthenticateRequests() throws Exception {
        User owner = createUser(true);
        User other = createUser(true);
        when(refreshTokens.issue(owner.getId())).thenReturn("opaque-refresh-token");

        String response = login(owner.getEmail(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.user.id").value(owner.getId()))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        var tokens = json.readTree(response);
        mvc.perform(get("/api/v1/users/me").param("userId", other.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get("accessToken").asString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(owner.getId()))
                .andExpect(jsonPath("$.email").value(owner.getEmail()))
                .andExpect(jsonPath("$.emailVerified").value(true));
        mvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get("refreshToken").asString()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void onlyVerifiedAccountsWithMatchingPasswordsCanReceiveTokens() throws Exception {
        User unverified = createUser(false);
        login(unverified.getEmail(), PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.details.reason").value("EMAIL_VERIFICATION_REQUIRED"));
        login(unverified.getEmail(), "incorrect-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.details").isEmpty());
        login("unknown@example.test", "incorrect-password").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.details").isEmpty());
        verify(refreshTokens, never()).issue(anyLong());
    }

    @Test
    void refreshRotatesTheTokenAndIssuesANewAccessTokenForTheOwner() throws Exception {
        User owner = createUser(true);
        when(refreshTokens.issue(owner.getId())).thenReturn(ORIGINAL_REFRESH_TOKEN);
        var session = new Credentials(owner.getId(), owner.getSessionVersion());
        when(refreshTokens.sessionOf(ORIGINAL_REFRESH_TOKEN)).thenReturn(session);
        when(refreshTokens.rotate(ORIGINAL_REFRESH_TOKEN, session)).thenReturn(REPLACEMENT_REFRESH_TOKEN);

        String loginBody = login(owner.getEmail(), PASSWORD)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var previous = json.readTree(loginBody);
        String refreshedBody = refresh(previous.get("refreshToken").asString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(3)))
                .andExpect(jsonPath("$.refreshToken").value(REPLACEMENT_REFRESH_TOKEN))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andReturn().getResponse().getContentAsString();

        String newAccessToken = json.readTree(refreshedBody).get("accessToken").asString();
        assertThat(newAccessToken).isNotBlank().isNotEqualTo(previous.get("accessToken").asString());
        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + newAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(owner.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"refreshToken\":\"   \"}"})
    void missingOrBlankRefreshTokenReturns400BeforeStorageLookup(String body) throws Exception {
        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void refreshRejectsUnknownTokensAndReportsUnavailableStorage() throws Exception {
        when(refreshTokens.sessionOf(ORIGINAL_REFRESH_TOKEN))
                .thenThrow(new CustomException(ErrorCode.UNAUTHORIZED))
                .thenThrow(new CustomException(ErrorCode.SERVICE_UNAVAILABLE));

        refresh(ORIGINAL_REFRESH_TOKEN).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        refresh(ORIGINAL_REFRESH_TOKEN).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        verify(refreshTokens, never()).rotate(anyString(), any(Credentials.class));
    }

    @Test
    void refreshRejectsDeletedAndUnverifiedOwnersBeforeRotation() throws Exception {
        User deleted = createUser(true);
        users.deleteById(deleted.getId());
        User unverified = createUser(false);
        when(refreshTokens.sessionOf(ORIGINAL_REFRESH_TOKEN)).thenReturn(
                new Credentials(deleted.getId(), 0), new Credentials(unverified.getId(), 0));

        refresh(ORIGINAL_REFRESH_TOKEN).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        refresh(ORIGINAL_REFRESH_TOKEN).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verify(refreshTokens, never()).rotate(anyString(), any(Credentials.class));
    }

    @Test
    void refreshReturnsNoNewTokensWhenRotationFails() throws Exception {
        User owner = createUser(true);
        var session = new Credentials(owner.getId(), owner.getSessionVersion());
        when(refreshTokens.sessionOf(ORIGINAL_REFRESH_TOKEN)).thenReturn(session);
        when(refreshTokens.rotate(ORIGINAL_REFRESH_TOKEN, session))
                .thenThrow(new CustomException(ErrorCode.UNAUTHORIZED))
                .thenThrow(new CustomException(ErrorCode.SERVICE_UNAVAILABLE));

        refresh(ORIGINAL_REFRESH_TOKEN).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
        refresh(ORIGINAL_REFRESH_TOKEN).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    private ResultActions refresh(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("refreshToken", token))));
    }

    private User createUser(boolean verified) {
        User user = User.createLocal(UUID.randomUUID() + "@example.test", passwords.encode(PASSWORD), "테스트");
        if (verified) {
            user.verifyEmail();
        }
        return users.saveAndFlush(user);
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new LoginRequest(email, password))));
    }
}
