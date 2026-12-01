package com.c0nnect.nutripick.domain.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.c0nnect.nutripick.domain.auth.dto.request.RefreshTokenRequest;
import com.c0nnect.nutripick.domain.auth.store.RefreshTokenStore;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.security.AccessTokenIssuer;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "NUTRIPICK_TEST_REDIS_PORT", matches = "[0-9]+")
class LogoutFlowTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired AccessTokenIssuer accessTokens;
    @Autowired RefreshTokenStore refreshTokens;
    @Autowired JsonMapper json;

    @DynamicPropertySource
    static void configureRedis(DynamicPropertyRegistry properties) {
        properties.add("spring.data.redis.host", () -> "127.0.0.1");
        properties.add("spring.data.redis.port", () -> System.getenv("NUTRIPICK_TEST_REDIS_PORT"));
    }

    @Test
    void logoutEndsOnlyTheSelectedSession() throws Exception {
        long owner = createUser();
        String access = accessTokens.issue(owner);
        String current = refreshTokens.issue(owner);
        String otherDevice = refreshTokens.issue(owner);

        logout(accessTokens.issue(createUser()), current).andExpect(status().isUnauthorized());
        logout(access, current).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        logout(access, current).andExpect(status().isUnauthorized());
        refresh(current).andExpect(status().isUnauthorized());

        var response = refresh(otherDevice).andExpect(status().isOk()).andReturn().getResponse();
        String rotated = json.readTree(response.getContentAsString()).get("refreshToken").asString();
        logout(access, otherDevice).andExpect(status().isUnauthorized());
        logout(access, rotated).andExpect(status().isOk());
    }

    @Test
    void logoutRequiresAuthenticationAndARefreshToken() throws Exception {
        long owner = createUser();
        String token = refreshTokens.issue(owner);
        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new RefreshTokenRequest(token))))
                .andExpect(status().isUnauthorized());
        String access = accessTokens.issue(owner);
        mvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        logout(access, token).andExpect(status().isOk());
    }

    private ResultActions logout(String access, String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(new RefreshTokenRequest(refreshToken))));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new RefreshTokenRequest(refreshToken))));
    }

    private long createUser() {
        User user = User.createLocal(UUID.randomUUID() + "@example.test", "unused-test-hash", "사용자");
        user.verifyEmail();
        return users.saveAndFlush(user).getId();
    }
}
