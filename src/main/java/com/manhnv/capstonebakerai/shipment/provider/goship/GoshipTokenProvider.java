package com.manhnv.capstonebakerai.shipment.provider.goship;

import com.manhnv.capstonebakerai.shipment.provider.GoshipProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

@Slf4j
@Component
public class GoshipTokenProvider {
    private static final Duration SKEW = Duration.ofMinutes(5);// làm mới sớm 5 phút

    private final GoshipProperties props;
    private final RestClient loginClient;
    private final ObjectMapper mapper = new ObjectMapper();

    private String token;
    private Instant expiresAt = Instant.EPOCH;

    public GoshipTokenProvider(GoshipProperties props) {
        this.props = props;
        // client riêng, KHÔNG gắn interceptor để tránh gọi đệ quy
        this.loginClient = RestClient.builder()
                .baseUrl(props.baseUrl())
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public synchronized String getToken() {
        if (token == null || Instant.now().isAfter(expiresAt.minus(SKEW))) {
            login();
        }
        return token;
    }

    /** Gọi khi nhận 401. staleToken = token vừa bị từ chối. */
    public synchronized String forceRefresh(String staleToken) {
        if (token != null && !token.equals(staleToken)) {
            return token;
        }
        login();
        return token;
    }

    private void login() {
        log.info("Goship: đang lấy access token mới");
        JsonNode res = loginClient.post()
                .uri("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "username", props.username(),
                        "password", props.password(),
                        "client_id", props.clientId(),
                        "client_secret", props.clientSecret()
                ))
                .retrieve()
                .body(JsonNode.class);

        String newToken = res.path("access_token").asText(null);
        if (newToken == null) {
            throw new IllegalStateException("Goship login không trả về access_token: " + res);
        }
        this.token = newToken;
        this.expiresAt = readJwtExp(newToken);
    }

    /** Đọc claim "exp" trong JWT; nếu lỗi thì giả định sống 1 ngày. */
    private Instant readJwtExp(String jwt) {
        try {
            String payload = jwt.split("\\.")[1];
            JsonNode node = mapper.readTree(Base64.getUrlDecoder().decode(payload));
            return Instant.ofEpochSecond(node.get("exp").asLong());
        } catch (Exception e) {
            return Instant.now().plus(Duration.ofDays(1));
        }
    }
}
