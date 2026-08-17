package com.example.learning.security.password;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
public class PwnedPasswordClient {

    private final WebClient webClient;
    private final PasswordPolicyProperties properties;

    @org.springframework.beans.factory.annotation.Autowired
    public PwnedPasswordClient(PasswordPolicyProperties properties) {
        this(properties, WebClient.builder()
                .baseUrl("https://api.pwnedpasswords.com")
                .defaultHeader(HttpHeaders.USER_AGENT, "EliteAcademy-Password-Policy/1.0")
                .build());
    }

    PwnedPasswordClient(PasswordPolicyProperties properties, WebClient webClient) {
        this.webClient = webClient;
        this.properties = properties;
    }

    public boolean isCompromised(String password) {
        String hash = sha1(password);
        String prefix = hash.substring(0, 5);
        String suffix = hash.substring(5);
        String response = webClient.get()
                .uri("/range/{prefix}", prefix)
                .header("Add-Padding", "true")
                .retrieve()
                .bodyToMono(String.class)
                .block(properties.getPwnedTimeout());
        if (response == null || response.isBlank()) {
            return false;
        }
        return response.lines()
                .map(line -> line.split(":", 2)[0])
                .anyMatch(suffix::equalsIgnoreCase);
    }

    private String sha1(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().withUpperCase()
                    .formatHex(digest.digest(password.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 缺少 SHA-1 实现", e);
        }
    }
}
