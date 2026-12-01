package com.c0nnect.nutripick.domain.auth.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.c0nnect.nutripick.domain.auth.service.verification.EmailVerificationService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class EmailVerificationControllerTest {
    @Test
    void sendUsesTheServletRemoteAddressEvenWhenForwardingHeadersArePresent() throws Exception {
        var verification = mock(EmailVerificationService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new EmailVerificationController(verification)).build();

        mvc.perform(post("/api/v1/auth/email-verification/send")
                        .with(request -> {
                            request.setRemoteAddr("192.0.2.8");
                            return request;
                        })
                        .header("Forwarded", "for=198.51.100.21")
                        .header("X-Forwarded-For", "203.0.113.16")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"member@example.test"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(true));

        verify(verification).send("member@example.test", "192.0.2.8");
    }
}
