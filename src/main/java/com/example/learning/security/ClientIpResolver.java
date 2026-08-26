package com.example.learning.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;

@Component
public class ClientIpResolver {
    private static final java.util.regex.Pattern IPV4 = java.util.regex.Pattern.compile("^\\d{1,3}(?:\\.\\d{1,3}){3}$");
    private final List<IpAddressMatcher> trustedProxies;
    private final int trustedProxyHops;

    @Autowired
    public ClientIpResolver(SecurityProperties properties) {
        this(validatedConfiguredProxies(properties), properties.getTrustedProxyHops());
    }

    /** 保留给轻量单元测试的默认单跳构造器。 */
    public ClientIpResolver(String configured) {
        this(configured, 1);
    }

    public ClientIpResolver(String configured, int trustedProxyHops) {
        this.trustedProxies = Arrays.stream(configured.split(","))
                .map(String::trim).filter(v -> !v.isEmpty()).map(IpAddressMatcher::new).toList();
        if (trustedProxyHops < 1) {
            throw new IllegalArgumentException("trustedProxyHops 必须大于 0");
        }
        this.trustedProxyHops = trustedProxyHops;
    }

    public String resolve(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        boolean trusted = trustedProxies.stream().anyMatch(matcher -> matcher.matches(remote));
        if (!trusted) {
            return remote;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return remote;
        }
        List<String> chain = Arrays.stream(forwarded.split(",", -1)).map(String::trim).toList();
        if (chain.size() < trustedProxyHops || chain.stream().anyMatch(value -> !isIpLiteral(value))) {
            return remote;
        }
        int clientIndex = chain.size() - trustedProxyHops;
        for (int index = clientIndex + 1; index < chain.size(); index++) {
            String proxy = chain.get(index);
            if (trustedProxies.stream().noneMatch(matcher -> matcher.matches(proxy))) {
                return remote;
            }
        }
        return chain.get(clientIndex);
    }

    private boolean isIpLiteral(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        if (IPV4.matcher(value).matches()) {
            return validIpv4(value);
        }
        // IPv6 必须显式带冒号，避免 InetAddress 将十六进制样式字符串当作主机名解析。
        if (!value.contains(":") || !value.matches("^[0-9a-fA-F:.]{2,64}$")) {
            return false;
        }
        try {
            return InetAddress.getByName(value) instanceof Inet6Address;
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean validIpv4(String value) {
        for (String part : value.split("\\.")) {
            if (part.length() > 1 && part.startsWith("0")) {
                return false;
            }
            try {
                int number = Integer.parseInt(part);
                if (number > 255) return false;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        try {
            return InetAddress.getByName(value) instanceof Inet4Address;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String validatedConfiguredProxies(SecurityProperties properties) {
        properties.validateForEnvironment(false);
        return properties.getTrustedProxies();
    }
}
