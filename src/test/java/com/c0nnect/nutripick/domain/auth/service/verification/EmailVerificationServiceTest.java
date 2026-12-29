package com.c0nnect.nutripick.domain.auth.service.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {
    private static final String REQUESTER = "192.0.2.8";
    private static final int MAX_REQUESTS = 3;
    private static final String ADDRESS = "Member@example.test";
    private static final VerificationCodeStore.Delivery DELIVERY = new VerificationCodeStore.Delivery("generation", "000123");
    @Mock private VerificationCodeStore codes;
    @Mock private JavaMailSender sender;
    private EmailVerificationService service;

    @BeforeEach
    void setUp() {
        var beans = new StaticListableBeanFactory();
        beans.addBean("smtp", sender);
        service = new EmailVerificationService(codes, beans.getBeanProvider(JavaMailSender.class),
                "no-reply@example.test", MAX_REQUESTS);
    }

    @Test
    void replacementIsActivatedAfterMailWasAccepted() {
        when(codes.reserve(ADDRESS)).thenReturn(DELIVERY);

        service.send("Member@EXAMPLE.TEST", REQUESTER);

        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        var order = inOrder(sender, codes);
        order.verify(codes).checkRequesterLimit(REQUESTER, MAX_REQUESTS);
        order.verify(codes).reserve(ADDRESS);
        order.verify(sender).send(message.capture());
        order.verify(codes).activate(ADDRESS, DELIVERY);
        assertThat(message.getValue().getTo()).containsExactly(ADDRESS);
        assertThat(message.getValue().getText()).contains(DELIVERY.code());
    }

    @Test
    void requesterLimitStopsDeliveryBeforeReservingACode() {
        doThrow(new CustomException(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED))
                .when(codes).checkRequesterLimit(REQUESTER, MAX_REQUESTS);

        assertThatThrownBy(() -> service.send(ADDRESS, REQUESTER)).isInstanceOfSatisfying(CustomException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED));

        verify(codes).checkRequesterLimit(REQUESTER, MAX_REQUESTS);
        verifyNoMoreInteractions(codes);
        verifyNoInteractions(sender);
    }

    @Test
    void recipientCooldownStillStopsAnAllowedRequesterBeforeSendingMail() {
        when(codes.reserve(ADDRESS)).thenThrow(new CustomException(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED));

        assertThatThrownBy(() -> service.send(ADDRESS, REQUESTER)).isInstanceOfSatisfying(CustomException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.EMAIL_VERIFICATION_RATE_LIMITED));

        var order = inOrder(codes);
        order.verify(codes).checkRequesterLimit(REQUESTER, MAX_REQUESTS);
        order.verify(codes).reserve(ADDRESS);
        verifyNoMoreInteractions(codes);
        verifyNoInteractions(sender);
    }

    @Test
    void failedDeliveryReleasesOnlyItsOwnReservation() {
        when(codes.reserve(ADDRESS)).thenReturn(DELIVERY);
        doThrow(new MailSendException("failed")).when(sender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> service.send(ADDRESS, REQUESTER)).isInstanceOfSatisfying(CustomException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.EMAIL_SEND_FAILED));
        verify(codes).cancel(ADDRESS, DELIVERY);
        verify(codes, never()).activate(anyString(), any());
    }

    @Test
    void cleanupOutageDoesNotMaskTheMailError() {
        when(codes.reserve(ADDRESS)).thenReturn(DELIVERY);
        doThrow(new MailSendException("failed")).when(sender).send(any(SimpleMailMessage.class));
        doThrow(new RedisConnectionFailureException("offline")).when(codes).cancel(ADDRESS, DELIVERY);

        assertThatThrownBy(() -> service.send(ADDRESS, REQUESTER)).isInstanceOfSatisfying(CustomException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.EMAIL_SEND_FAILED));
    }

    @Test
    void confirmAndSignupUseTheSameCanonicalAddress() {
        when(codes.exchange(ADDRESS, "000123")).thenReturn("opaque-proof");
        var response = service.confirm("Member@Example.Test", "000123");

        assertThat(response.email()).isEqualTo(ADDRESS);
        assertThat(response.emailVerified()).isTrue();
        assertThat(response.signupToken()).isEqualTo("opaque-proof");
        when(codes.reserveSignupToken(ADDRESS, "opaque-proof")).thenReturn("reservation-id");
        String reservation = service.reserveSignupToken("Member@EXAMPLE.TEST", response.signupToken());
        assertThat(reservation).isEqualTo("reservation-id");
        verify(codes).reserveSignupToken(ADDRESS, "opaque-proof");
        service.finishSignupToken("Member@EXAMPLE.TEST", response.signupToken(), reservation, true);
        verify(codes).finishSignupToken(ADDRESS, "opaque-proof", reservation, true);
    }
}
