package com.example.learning.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecurityPropertiesTest {

    @Test
    void acceptsExactIpv4AndIpv6CidrEntries() {
        SecurityProperties properties = new SecurityProperties();
        properties.setTrustedProxies("10.0.0.0/8, 2001:db8::/32");
        properties.setTrustedProxyHops(2);

        assertDoesNotThrow(() -> properties.validateForEnvironment(true));
    }

    @Test
    void productionRejectsBlankBroadAndHostnameProxySettings() {
        SecurityProperties properties = new SecurityProperties();
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(true));

        properties.setTrustedProxies("0.0.0.0/0");
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(true));

        properties.setTrustedProxies("proxy.internal");
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(true));

        properties.setTrustedProxies("::/0");
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(true));

        properties.setTrustedProxies("10.0.0.1,,10.0.0.2");
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(true));
    }

    @Test
    void rejectsInvalidPrefixAndHopCount() {
        SecurityProperties properties = new SecurityProperties();
        properties.setTrustedProxies("10.0.0.1/33");
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(false));

        properties.setTrustedProxies("10.0.0.1");
        properties.setTrustedProxyHops(0);
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(false));

        properties.setTrustedProxyHops(9);
        assertThrows(IllegalStateException.class, () -> properties.validateForEnvironment(false));
    }
}
