package com.c0nnect.nutripick.domain.auth.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.c0nnect.nutripick.domain.auth.service.reset.PasswordResetService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PasswordResetControllerTest {
    private final PasswordResetService passwords = mock(PasswordResetService.class);
    private final MockMvc http = MockMvcBuilders.standaloneSetup(new PasswordResetController(passwords)).build();

    @Test
    void forwardedHeadersCannotSelectADifferentRequesterQuota() throws Exception {
        http.perform(post("/api/v1/auth/password-reset/request")
                        .with(request -> {
                            request.setRemoteAddr("192.0.2.15");
                            return request;
                        })
                        .header("X-Forwarded-For", "198.51.100.21")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"member@example.test"}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sent").value(true));
        verify(passwords).request("member@example.test", "192.0.2.15");
    }

    @Test
    void malformedResetTokensAreRejectedBeforeLookingUpAnAccount() throws Exception {
        http.perform(post("/api/v1/auth/password-reset/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"member@example.test","token":"unexpected","newPassword":"newpassword"}
                                """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(passwords);
    }
}
