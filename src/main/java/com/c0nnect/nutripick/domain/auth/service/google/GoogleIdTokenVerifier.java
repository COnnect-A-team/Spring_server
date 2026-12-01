package com.c0nnect.nutripick.domain.auth.service.google;

import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

@Component
public class GoogleIdTokenVerifier {
    private final String clientId;
    private final NimbusJwtDecoder decoder;

    @Autowired
    public GoogleIdTokenVerifier(@Value("${nutripick.google.client-id}") String clientId) {
        this(clientId, NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
                .jwsAlgorithm(SignatureAlgorithm.RS256).build());
    }

    GoogleIdTokenVerifier(String clientId, NimbusJwtDecoder decoder) {
        this.clientId = clientId;
        this.decoder = decoder;
        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setAllowEmptyExpiryClaim(false);
        decoder.setJwtValidator(timestamps);
    }

    public record Identity(String subject, String email, String name, boolean googleManagesEmail) {}

    public Identity verify(String idToken) {
        if (clientId.isBlank()) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (BadJwtException invalid) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        } catch (JwtException unavailable) {
            throw new CustomException(ErrorCode.SERVICE_UNAVAILABLE);
        }

        String issuer = jwt.getClaimAsString("iss");
        if (!("https://accounts.google.com".equals(issuer) || "accounts.google.com".equals(issuer))
                || !List.of(clientId).equals(jwt.getAudience())
                || !Boolean.TRUE.equals(jwt.getClaims().get("email_verified"))) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }
        String subject = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        if (subject == null || subject.isBlank() || subject.length() > 255
                || email == null || email.length() > 255 || email.lastIndexOf('@') <= 0 || email.endsWith("@")) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }
        String name = jwt.getClaimAsString("name");
        if (name == null || name.isBlank()) {
            name = email.substring(0, email.lastIndexOf('@'));
        }
        int length = Math.min(100, name.codePointCount(0, name.length()));
        String emailDomain = email.substring(email.lastIndexOf('@') + 1);
        boolean workspace = jwt.getClaims().get("hd") instanceof String domain && !domain.isBlank();
        return new Identity(subject, email, name.substring(0, name.offsetByCodePoints(0, length)),
                "gmail.com".equalsIgnoreCase(emailDomain) || workspace);
    }
}
