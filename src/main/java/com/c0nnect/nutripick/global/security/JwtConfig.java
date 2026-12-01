package com.c0nnect.nutripick.global.security;

import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration(proxyBeanMethods = false)
public class JwtConfig {
    private static final OAuth2Error INVALID_SESSION = new OAuth2Error("invalid_token", "Invalid login session", null);

    @Bean
    SecretKey jwtSigningKey(@Value("${nutripick.jwt.secret}") String encodedKey) {
        byte[] key = Base64.getDecoder().decode(encodedKey);
        if (key.length < 32) {
            throw new IllegalArgumentException("NUTRIPICK_JWT_SECRET must contain at least 32 bytes after Base64 decoding");
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey key, UserRepository users) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setAllowEmptyExpiryClaim(false);
        var claims = new DelegatingOAuth2TokenValidator<Jwt>(
                timestamps,
                new JwtClaimValidator<>(JwtClaimNames.ISS, AccessTokenIssuer.ISSUER::equals),
                new JwtClaimValidator<>(AccessTokenIssuer.TOKEN_USE, AccessTokenIssuer.ACCESS::equals),
                new JwtClaimValidator<>(JwtClaimNames.SUB, JwtConfig::isUserId));
        decoder.setJwtValidator(jwt -> {
            var result = claims.validate(jwt);
            if (result.hasErrors()) return result;
            return validateSession(jwt, users);
        });
        return decoder;
    }

    private static OAuth2TokenValidatorResult validateSession(Jwt jwt, UserRepository users) {
        // Tokens issued before session versioning belong to the user's initial session version.
        Object claim = jwt.getClaims().getOrDefault(AccessTokenIssuer.SESSION_VERSION, 0L);
        if (!(claim instanceof Long || claim instanceof Integer) || ((Number) claim).longValue() < 0) {
            return OAuth2TokenValidatorResult.failure(INVALID_SESSION);
        }
        long version = ((Number) claim).longValue();
        try {
            var current = users.findSessionVersionById(Long.parseLong(jwt.getSubject()));
            if (current.isPresent() && current.get() == version) return OAuth2TokenValidatorResult.success();
        } catch (DataAccessException unavailable) {
            throw new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.TEMPORARILY_UNAVAILABLE),
                    "Session version lookup failed", unavailable);
        }
        return OAuth2TokenValidatorResult.failure(INVALID_SESSION);
    }

    private static boolean isUserId(Object subject) {
        if (!(subject instanceof String value)) {
            return false;
        }
        try {
            long userId = Long.parseLong(value);
            return userId > 0 && Long.toString(userId).equals(value);
        } catch (NumberFormatException exception) {
            return false;
        }
    }
}
