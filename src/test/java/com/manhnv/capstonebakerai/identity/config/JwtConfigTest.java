package com.manhnv.capstonebakerai.identity.config;

import com.manhnv.capstonebakerai.identity.security.ActiveUserJwtValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * Unit test cases for JwtConfig (secret key, encoder and decoder beans).
 * UTCID numbers match sheets "JwtSecretKey" and "JwtDecoder" in Report5_Unit Test.
 */
public class JwtConfigTest {

    private static final String ISSUER = "capstone-baker-ai";

    private final JwtConfig jwtConfig = new JwtConfig();

    private static String base64OfLength(int bytes, char fill) {
        return Base64.getEncoder().encodeToString(String.valueOf(fill).repeat(bytes).getBytes(StandardCharsets.US_ASCII));
    }

    // ================= jwtSecretKey =================
    @Nested
    class JwtSecretKey {

        // UTCID01
        @Test
        void jwtSecretKey_32ByteSecret_shouldCreateHmacSha256Key() {
            SecretKey key = jwtConfig.jwtSecretKey(base64OfLength(32, 'k'));

            assertThat(key.getAlgorithm()).isEqualTo("HmacSHA256");
            assertThat(key.getEncoded()).hasSize(32);
        }

        // UTCID02
        @Test
        void jwtSecretKey_64ByteSecret_shouldCreateKey() {
            assertThat(jwtConfig.jwtSecretKey(base64OfLength(64, 'k')).getEncoded()).hasSize(64);
        }

        // UTCID03
        @Test
        void jwtSecretKey_31ByteSecret_shouldFailStartup() {
            assertThatThrownBy(() -> jwtConfig.jwtSecretKey(base64OfLength(31, 'k')))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("JWT secret must contain at least 32 bytes");
        }

        // UTCID04
        @Test
        void jwtSecretKey_secretNotBase64_shouldFailStartup() {
            assertThatThrownBy(() -> jwtConfig.jwtSecretKey("@@not-base64@@"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    // ================= jwtEncoder + jwtDecoder =================
    @Nested
    class EncoderAndDecoder {

        private JwtEncoder encoder;
        private JwtDecoder decoder;

        @BeforeEach
        void setUp() {
            SecretKey key = jwtConfig.jwtSecretKey(base64OfLength(32, 'k'));
            encoder = jwtConfig.jwtEncoder(key);
            // Account checks are covered by ActiveUserJwtValidatorTest.
            ActiveUserJwtValidator activeUser = mock(ActiveUserJwtValidator.class);
            lenient().when(activeUser.validate(any())).thenReturn(OAuth2TokenValidatorResult.success());
            decoder = jwtConfig.jwtDecoder(key, ISSUER, activeUser);
        }

        /** Same header and claims as AuthenticationServiceImpl.issueTokenPair. */
        private String token(JwtEncoder jwtEncoder, String issuer, Instant issuedAt, Instant expiresAt) {
            JwtClaimsSet claims = JwtClaimsSet.builder()
                    .issuer(issuer)
                    .subject("4b0c3f4e-7a3f-4b8e-9d1c-2f6a8e5b7c11")
                    .issuedAt(issuedAt)
                    .expiresAt(expiresAt)
                    .claim("role", "CUSTOMER")
                    .build();
            return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                    .getTokenValue();
        }

        private String validToken() {
            Instant now = Instant.now();
            return token(encoder, ISSUER, now, now.plusSeconds(3600));
        }

        // UTCID01
        @Test
        void decode_tokenIssuedByEncoder_shouldReturnSameClaims() {
            Jwt jwt = decoder.decode(validToken());

            assertThat(jwt.getSubject()).isEqualTo("4b0c3f4e-7a3f-4b8e-9d1c-2f6a8e5b7c11");
            assertThat(jwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
            assertThat(jwt.getClaimAsString("iss")).isEqualTo(ISSUER);
            assertThat(jwt.getHeaders().get("alg")).isEqualTo("HS256");
        }

        // UTCID02
        @Test
        void decode_tokenFromOtherIssuer_shouldReject() {
            Instant now = Instant.now();
            String token = token(encoder, "another-service", now, now.plusSeconds(3600));

            assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtValidationException.class);
        }

        // UTCID03
        @Test
        void decode_tokenExpired2MinutesAgo_shouldReject() {
            Instant now = Instant.now();
            String token = token(encoder, ISSUER, now.minusSeconds(3720), now.minusSeconds(120));

            assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtValidationException.class);
        }

        // UTCID04
        @Test
        void decode_tokenExpired30SecondsAgo_shouldAcceptWithin60SecondClockSkew() {
            Instant now = Instant.now();
            String token = token(encoder, ISSUER, now.minusSeconds(3630), now.minusSeconds(30));

            assertThat(decoder.decode(token).getSubject()).isEqualTo("4b0c3f4e-7a3f-4b8e-9d1c-2f6a8e5b7c11");
        }

        // UTCID05
        @Test
        void decode_tokenSignedWithOtherSecret_shouldReject() {
            JwtEncoder otherEncoder = jwtConfig.jwtEncoder(jwtConfig.jwtSecretKey(base64OfLength(32, 'x')));
            Instant now = Instant.now();
            String token = token(otherEncoder, ISSUER, now, now.plusSeconds(3600));

            assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(BadJwtException.class);
        }

        // UTCID06
        @Test
        void decode_tokenWithTamperedPayload_shouldReject() {
            String[] parts = validToken().split("\\.");
            String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                    .replace("CUSTOMER", "MANAGER");
            String tampered = parts[0] + "."
                    + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                    + "." + parts[2];

            assertThatThrownBy(() -> decoder.decode(tampered)).isInstanceOf(BadJwtException.class);
        }

        // UTCID07
        @Test
        void decode_malformedToken_shouldReject() {
            assertThatThrownBy(() -> decoder.decode("not.a.jwt")).isInstanceOf(BadJwtException.class);
        }
    }
}
