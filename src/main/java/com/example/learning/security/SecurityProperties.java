package com.example.learning.security;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.validation.annotation.Validated;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** app.security 下与入口边界有关的强校验配置。 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app.security")
public class SecurityProperties {

    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9a-fA-F:.]+$");
    private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(?:\\.\\d{1,3}){3}$");

    private String trustedProxies = "";

    /** X-Forwarded-For 中从右侧回退的可信链路深度，至少包含客户端项。 */
    @Min(1)
    @Max(8)
    private int trustedProxyHops = 1;

    public List<String> trustedProxyEntries() {
        return Arrays.stream(trustedProxies == null ? new String[0] : trustedProxies.split(",", -1))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    public void validateForEnvironment(boolean production) {
        List<String> entries = trustedProxyEntries();
        if (production && entries.isEmpty()) {
            throw new IllegalStateException("生产环境必须配置精确的 TRUSTED_PROXIES");
        }
        if (trustedProxies != null && !trustedProxies.isBlank()
                && entries.size() != Arrays.stream(trustedProxies.split(",", -1)).map(String::trim).count()) {
            throw new IllegalStateException("TRUSTED_PROXIES 不得包含空条目");
        }
        if (trustedProxyHops < 1 || trustedProxyHops > 8) {
            throw new IllegalStateException("TRUSTED_PROXY_HOPS 必须在 1 到 8 之间");
        }
        for (String entry : entries) {
            if ("0.0.0.0/0".equals(entry) || "::/0".equalsIgnoreCase(entry)) {
                throw new IllegalStateException("TRUSTED_PROXIES 不允许使用全网段");
            }
            validateExactIpOrCidr(entry);
        }
    }

    private void validateExactIpOrCidr(String entry) {
        String[] parts = entry.split("/", -1);
        if (parts.length > 2 || parts[0].isBlank() || !IP_LITERAL.matcher(parts[0]).matches()) {
            throw new IllegalStateException("TRUSTED_PROXIES 仅允许精确 IP 或 CIDR");
        }
        InetAddress address;
        try {
            address = InetAddress.getByName(parts[0]);
        } catch (Exception exception) {
            throw new IllegalStateException("TRUSTED_PROXIES 包含非法 IP/CIDR", exception);
        }
        if (address instanceof Inet4Address && !validIpv4(parts[0])) {
            throw new IllegalStateException("TRUSTED_PROXIES 包含非法 IPv4 地址");
        }
        int maxPrefix = address instanceof Inet4Address ? 32 : address instanceof Inet6Address ? 128 : -1;
        if (maxPrefix < 0) {
            throw new IllegalStateException("TRUSTED_PROXIES 仅允许 IPv4 或 IPv6");
        }
        if (parts.length == 2) {
            try {
                int prefix = Integer.parseInt(parts[1]);
                if (prefix < 0 || prefix > maxPrefix) {
                    throw new NumberFormatException("prefix out of range");
                }
            } catch (NumberFormatException exception) {
                throw new IllegalStateException("TRUSTED_PROXIES 包含非法 CIDR 前缀", exception);
            }
        }
        try {
            new IpAddressMatcher(entry);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("TRUSTED_PROXIES 包含非法 IP/CIDR", exception);
        }
    }

    private boolean validIpv4(String value) {
        if (!IPV4.matcher(value).matches()) {
            return false;
        }
        for (String part : value.split("\\.")) {
            if (part.length() > 1 && part.startsWith("0")) {
                return false;
            }
            if (Integer.parseInt(part) > 255) {
                return false;
            }
        }
        return true;
    }
}
