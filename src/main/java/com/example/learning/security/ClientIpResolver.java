package com.example.learning.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class ClientIpResolver {
    private final List<IpAddressMatcher> trustedProxies;

    public ClientIpResolver(@Value("${app.security.trusted-proxies:}") String configured) {
        this.trustedProxies = Arrays.stream(configured.split(","))
                .map(String::trim).filter(v -> !v.isEmpty()).map(IpAddressMatcher::new).toList();
    }

    public String resolve(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        boolean trusted = trustedProxies.stream().anyMatch(matcher -> matcher.matches(remote));
        if (trusted) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String candidate = forwarded.split(",")[0].trim();
                if (candidate.matches("^[0-9a-fA-F:.]{2,64}$")) return candidate;
            }
        }
        return remote;
    }
}
