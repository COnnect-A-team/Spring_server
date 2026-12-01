package com.c0nnect.nutripick.global.security;

import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
public class AccessTokenIssuer {
    public static final Duration LIFETIME = Duration.ofHours(1);
    static final String ISSUER = "nutripick";
    static final String TOKEN_USE = "token_use";
    static final String SESSION_VERSION = "session_version";
    static final String ACCESS = "access";

    private final JwtEncoder encoder;
    private final UserRepository users;

    public AccessTokenIssuer(JwtEncoder encoder, UserRepository users) {
        this.encoder = encoder;
        this.users = users;
    }

    public String issue(long userId) {
        long version = users.findById(userId).map(User::getSessionVersion)
                .orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        return issue(userId, version);
    }

    public String issue(long userId, long sessionVersion) {
        if (userId <= 0) {
            throw new IllegalArgumentException("User ID must be positive");
        }
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plus(LIFETIME))
                .claim(TOKEN_USE, ACCESS)
                .claim(SESSION_VERSION, sessionVersion)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
