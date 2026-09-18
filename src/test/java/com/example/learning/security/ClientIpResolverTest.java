package com.example.learning.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpResolverTest {
    @Test
    void ignoresSpoofedForwardedHeaderFromUntrustedPeer() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.10");
        request.addHeader("X-Forwarded-For", "1.2.3.4");
        assertEquals("203.0.113.10", resolver.resolve(request));
    }

    @Test
    void acceptsForwardedHeaderOnlyFromTrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "198.51.100.8");
        assertEquals("198.51.100.8", resolver.resolve(request));
    }

    @Test
    void resolvesFixedTwoHopChainFromRightToLeft() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8", 2);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "2001:db8::8, 10.2.3.4");

        assertEquals("2001:db8::8", resolver.resolve(request));
    }

    @Test
    void rejectsMalformedOrUntrustedProxyChain() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8", 2);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "198.51.100.8, 203.0.113.5");
        assertEquals("10.1.2.3", resolver.resolve(request));

        request.removeHeader("X-Forwarded-For");
        request.addHeader("X-Forwarded-For", "not-an-ip, 10.2.3.4");
        assertEquals("10.1.2.3", resolver.resolve(request));
    }

    @Test
    void rejectsHostnameLikeOrInvalidIpv4ForwardedValues() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "face");
        assertEquals("10.1.2.3", resolver.resolve(request));

        request.removeHeader("X-Forwarded-For");
        request.addHeader("X-Forwarded-For", "999.1.1.1");
        assertEquals("10.1.2.3", resolver.resolve(request));
    }

    @Test
    void rejectsEmptyAndDuplicatedMalformedChainElements() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8", 2);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "198.51.100.8, , 10.2.3.4");
        assertEquals("10.1.2.3", resolver.resolve(request));

        request.removeHeader("X-Forwarded-For");
        request.addHeader("X-Forwarded-For", "198.51.100.8, 10.2.3.4, 10.2.3.4");
        assertEquals("10.2.3.4", resolver.resolve(request),
                "固定两跳只取右起第二个地址，不把最左侧附加值当客户端");
    }

    @Test
    void supportsAnIpv6RemoteProxyAndRejectsAnUntrustedIpv6MiddleHop() {
        ClientIpResolver resolver = new ClientIpResolver("2001:db8:10::/48", 2);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("2001:db8:10::1");
        request.addHeader("X-Forwarded-For", "2001:db8:20::8, 2001:db8:10::2");
        assertEquals("2001:db8:20::8", resolver.resolve(request));

        request.removeHeader("X-Forwarded-For");
        request.addHeader("X-Forwarded-For", "2001:db8:20::8, 2001:db8:99::2");
        assertEquals("2001:db8:10::1", resolver.resolve(request));
    }

    @Test
    void rejectsIpv4WithLeadingZerosAndBracketedIpv6() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "010.1.1.1");
        assertEquals("10.1.2.3", resolver.resolve(request));

        request.removeHeader("X-Forwarded-For");
        request.addHeader("X-Forwarded-For", "[2001:db8::8]");
        assertEquals("10.1.2.3", resolver.resolve(request));
    }
}
