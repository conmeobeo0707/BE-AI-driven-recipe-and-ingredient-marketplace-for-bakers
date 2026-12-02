package com.manhnv.capstonebakerai.identity.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test cases for StompAuthChannelInterceptor.preSend (JWT check on WebSocket CONNECT).
 * UTCID numbers match sheet "StompAuthInterceptor" in Report5_Unit Test.
 */
@ExtendWith(MockitoExtension.class)
public class StompAuthChannelInterceptorTest {

    private static final String TOKEN = "header.payload.signature";

    @Mock JwtDecoder jwtDecoder;
    @Mock MessageChannel channel;

    private StompAuthChannelInterceptor interceptor;
    private final String userId = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        interceptor = new StompAuthChannelInterceptor(jwtDecoder);
    }

    /** Builds an inbound STOMP frame whose accessor stays mutable, as StompSubProtocolHandler does. */
    private static Message<byte[]> frame(StompCommand command, String authorization) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        if (authorization != null) {
            accessor.setNativeHeader("Authorization", authorization);
        }
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static StompHeaderAccessor accessorOf(Message<?> message) {
        return StompHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
    }

    private Jwt jwt() {
        Instant now = Instant.now();
        return Jwt.withTokenValue(TOKEN).header("alg", "HS256").subject(userId)
                .issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
    }

    // UTCID01
    @Test
    void preSend_connectWithValidBearerToken_shouldAttachUser() {
        when(jwtDecoder.decode(TOKEN)).thenReturn(jwt());
        Message<byte[]> message = frame(StompCommand.CONNECT, "Bearer " + TOKEN);

        Message<?> result = interceptor.preSend(message, channel);

        assertThat(result).isSameAs(message);
        assertThat(accessorOf(result).getUser())
                .isInstanceOf(UsernamePasswordAuthenticationToken.class)
                .extracting(principal -> principal.getName())
                .isEqualTo(userId);
        verify(jwtDecoder).decode(TOKEN);
    }

    // UTCID02
    @Test
    void preSend_connectWithoutAuthorizationHeader_shouldRejectAsMissingToken() {
        Message<byte[]> message = frame(StompCommand.CONNECT, null);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Missing bearer token for WebSocket handshake");
        verifyNoInteractions(jwtDecoder);
    }

    // UTCID03
    @Test
    void preSend_connectWithBasicScheme_shouldRejectAsMissingToken() {
        Message<byte[]> message = frame(StompCommand.CONNECT, "Basic dXNlcjpwYXNz");

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Missing bearer token for WebSocket handshake");
        verifyNoInteractions(jwtDecoder);
    }

    // UTCID04
    @Test
    void preSend_connectWithLowercaseBearer_shouldRejectAsMissingToken() {
        Message<byte[]> message = frame(StompCommand.CONNECT, "bearer " + TOKEN);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Missing bearer token for WebSocket handshake");
        verifyNoInteractions(jwtDecoder);
    }

    // UTCID05
    @Test
    void preSend_connectWithExpiredToken_shouldRejectAsInvalidToken() {
        when(jwtDecoder.decode(TOKEN)).thenThrow(new JwtValidationException("Jwt expired",
                List.of(new OAuth2Error("invalid_token", "Jwt expired", null))));
        Message<byte[]> message = frame(StompCommand.CONNECT, "Bearer " + TOKEN);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid token for WebSocket handshake");
        assertThat(accessorOf(message).getUser()).isNull();
    }

    // UTCID06
    @Test
    void preSend_connectWithMalformedToken_shouldRejectAsInvalidToken() {
        when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("Malformed token"));
        Message<byte[]> message = frame(StompCommand.CONNECT, "Bearer not-a-jwt");

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid token for WebSocket handshake");
    }

    // UTCID07
    @Test
    void preSend_subscribeFrameWithoutToken_shouldPassThrough() {
        Message<byte[]> message = frame(StompCommand.SUBSCRIBE, null);

        Message<?> result = interceptor.preSend(message, channel);

        assertThat(result).isSameAs(message);
        assertThat(accessorOf(result).getUser()).isNull();
        verifyNoInteractions(jwtDecoder);
    }

    // UTCID08
    @Test
    void preSend_nonStompMessage_shouldPassThrough() {
        Message<String> message = MessageBuilder.withPayload("plain").build();

        Message<?> result = interceptor.preSend(message, channel);

        assertThat(result).isSameAs(message);
        verifyNoInteractions(jwtDecoder);
    }
}
