package com.example.learning.security.password;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PwnedPasswordClientTest {
    @Test
    void sendsOnlyFiveCharacterPrefixAndPaddingHeader() {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        ExchangeFunction exchange = request -> {
            captured.set(request);
            return Mono.just(ClientResponse.create(HttpStatus.OK).body("00000000000000000000000000000000000:0").build());
        };
        PasswordPolicyProperties properties = new PasswordPolicyProperties();
        properties.setPwnedTimeout(Duration.ofSeconds(1));
        PwnedPasswordClient client = new PwnedPasswordClient(properties,
                WebClient.builder().baseUrl("https://example.test").exchangeFunction(exchange).build());

        assertFalse(client.isCompromised("NorthStar#River_2026&Oak"));
        ClientRequest request = captured.get();
        String path = request.url().getPath();
        assertEquals(5, path.substring(path.lastIndexOf('/') + 1).length());
        assertEquals("true", request.headers().getFirst("Add-Padding"));
    }
}
