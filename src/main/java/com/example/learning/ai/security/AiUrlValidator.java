package com.example.learning.ai.security;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AiProtocol;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * 校验并规范化个人 AI API Base URL（防 SSRF + 与前端预览完全一致的端点拼装规则）。
 */
@Component
public class AiUrlValidator {

    private final AiProperties aiProperties;

    public AiUrlValidator(AiProperties aiProperties) {
        this.aiProperties = aiProperties;
    }

    public String validateAndNormalizeBaseUrl(String rawUrl) {
        URI uri = parseSafeUri(rawUrl);
        enforcePublicNetwork(uri.getHost());
        return stripTrailingSlashes(uri.toString());
    }

    public String validateAndResolveEndpoint(String baseUrl, AiProtocol protocol) {
        String normalized = validateAndNormalizeBaseUrl(baseUrl);
        return resolveEndpoint(normalized, protocol);
    }

    public static String resolveEndpoint(String normalizedBaseUrl, AiProtocol protocol) {
        String clean = stripTrailingSlashes(normalizedBaseUrl);
        URI uri;
        try {
            uri = new URI(clean);
        } catch (URISyntaxException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 格式无效");
        }
        String path = uri.getPath() == null ? "" : uri.getPath().replaceAll("/+$", "");
        if (protocol == AiProtocol.ANTHROPIC) {
            if (path.endsWith("/messages")) {
                return clean;
            }
            if (path.endsWith("/v1")) {
                return clean + "/messages";
            }
            return clean + "/v1/messages";
        }
        // OpenAI 兼容
        if (path.endsWith("/chat/completions")) {
            return clean;
        }
        if (path.isEmpty()) {
            return clean + "/v1/chat/completions";
        }
        return clean + "/chat/completions";
    }

    private URI parseSafeUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 不能为空");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > 500) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 长度不能超过 500 字符");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch <= 0x20 || ch == 0x7F) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 包含非法空白或控制字符");
            }
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 格式无效");
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 必须包含协议头（https:// 或 http://）");
        }
        String lowerScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"https".equals(lowerScheme) && !"http".equals(lowerScheme)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 仅支持 https:// 或 http://");
        }
        if (uri.getRawUserInfo() != null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 不得包含认证凭据信息");
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 请只填基础地址，勿附带查询参数或 # 锚点");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 缺少有效域名");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 端口号无效");
        }
        try {
            String path = uri.getPath() == null ? "" : stripTrailingSlashes(uri.getPath());
            return new URI(lowerScheme, null, host.toLowerCase(Locale.ROOT), port, path, null, null);
        } catch (URISyntaxException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 格式无效");
        }
    }

    private void enforcePublicNetwork(String host) {
        if (aiProperties != null && aiProperties.isAllowPrivateUrls()) {
            return;
        }
        String lower = host.toLowerCase(Locale.ROOT);
        if (lower.equals("localhost")
                || lower.endsWith(".localhost")
                || lower.endsWith(".local")
                || lower.endsWith(".internal")
                || lower.endsWith(".localdomain")
                || lower.equals("ip6-localhost")
                || lower.equals("metadata.google.internal")) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 不可指向本机或内网域名");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "无法解析 API Base URL 域名，请检查地址是否正确");
        }
        if (addresses.length == 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 未解析到有效地址");
        }
        for (InetAddress address : addresses) {
            if (isNonPublicAddress(address)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "API Base URL 不可指向内网、回环或保留 IP 地址");
            }
        }
    }

    static boolean isNonPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        if (address instanceof Inet4Address && raw.length == 4) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            // 0.0.0.0/8, 100.64.0.0/10 (CGNAT / 云内网常见网段), 169.254.0.0/16 (云元数据), 192.0.0.0/24, 198.18.0.0/15, >=224
            if (b0 == 0 || b0 == 10 || b0 == 127) return true;
            if (b0 == 100 && b1 >= 64 && b1 <= 127) return true;
            if (b0 == 169 && b1 == 254) return true;
            if (b0 == 172 && b1 >= 16 && b1 <= 31) return true;
            if (b0 == 192 && b1 == 168) return true;
            if (b0 == 192 && b1 == 0 && ((raw[2] & 0xFF) == 0 || (raw[2] & 0xFF) == 2)) return true;
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return true;
            if (b0 == 198 && b1 == 51 && (raw[2] & 0xFF) == 100) return true;
            if (b0 == 203 && b1 == 0 && (raw[2] & 0xFF) == 113) return true;
            if (b0 >= 224) return true;
        }
        if (address instanceof Inet6Address && raw.length == 16) {
            int first = raw[0] & 0xFF;
            // fc00::/7 Unique Local Address (ULA) & fec0::/10 deprecated site-local & ff00::/8 multicast
            if ((first & 0xFE) == 0xFC || first == 0xFF) return true;
            if (first == 0xFE && ((raw[1] & 0xC0) == 0x80 || (raw[1] & 0xC0) == 0xC0)) return true;
            // Check IPv4-mapped / IPv4-compatible IPv6 addresses ::ffff:0:0/96
            boolean zeroPrefix = true;
            for (int i = 0; i < 10; i++) {
                if (raw[i] != 0) { zeroPrefix = false; break; }
            }
            if (zeroPrefix && ((raw[10] == (byte) 0xFF && raw[11] == (byte) 0xFF) || (raw[10] == 0 && raw[11] == 0))) {
                byte[] v4 = new byte[]{raw[12], raw[13], raw[14], raw[15]};
                try {
                    return isNonPublicAddress(InetAddress.getByAddress(v4));
                } catch (UnknownHostException ignored) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String stripTrailingSlashes(String value) {
        return value == null ? "" : value.replaceAll("/+$", "");
    }
}
