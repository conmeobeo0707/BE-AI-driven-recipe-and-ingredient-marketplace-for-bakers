package com.manhnv.capstonebakerai.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;

import java.security.Principal;

/** Logs the STOMP session lifecycle so client-reported connect/subscribe times
 * can be matched against the server side when a live notification goes missing. */
@Slf4j
@Component
public class WebSocketSessionLogger {

    @EventListener
    public void onConnected(SessionConnectedEvent event) {
        log.info("[WS] CONNECTED user={} session={}", userOf(event.getUser()), sessionOf(event.getMessage()));
    }

    @EventListener
    public void onSubscribe(SessionSubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        log.info("[WS] SUBSCRIBE user={} session={} destination={}",
                userOf(event.getUser()), accessor.getSessionId(), accessor.getDestination());
    }

    @EventListener
    public void onUnsubscribe(SessionUnsubscribeEvent event) {
        log.info("[WS] UNSUBSCRIBE user={} session={}", userOf(event.getUser()), sessionOf(event.getMessage()));
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        log.info("[WS] DISCONNECT user={} session={} closeStatus={}",
                userOf(event.getUser()), event.getSessionId(), event.getCloseStatus());
    }

    private static String userOf(Principal user) {
        return user == null ? "anonymous" : user.getName();
    }

    private static String sessionOf(org.springframework.messaging.Message<?> message) {
        return StompHeaderAccessor.wrap(message).getSessionId();
    }
}
