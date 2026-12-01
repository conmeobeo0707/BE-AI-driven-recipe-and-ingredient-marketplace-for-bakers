package com.manhnv.capstonebakerai.shipment.provider.goship;

import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class GoshipAuthInterceptor implements ClientHttpRequestInterceptor {

    private final GoshipTokenProvider tokenProvider;

    public GoshipAuthInterceptor(GoshipTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        String token = tokenProvider.getToken();
        request.getHeaders().setBearerAuth(token);
        ClientHttpResponse response = execution.execute(request, body);

        if (response.getStatusCode().value() == 401) {
            response.close();
            String fresh = tokenProvider.forceRefresh(token);
            request.getHeaders().setBearerAuth(fresh);
            return execution.execute(request, body); // retry đúng 1 lần
        }
        return response;
    }
}
