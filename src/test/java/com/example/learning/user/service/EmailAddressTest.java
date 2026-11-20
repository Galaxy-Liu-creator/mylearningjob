package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EmailAddressTest {
    @Test
    void canonicalizesDifferentProvidersWithoutAnAllowlist() {
        for (String domain : new String[]{"qq.com", "163.com", "gmail.com", "outlook.com", "example.test"}) {
            assertEquals("learner+study@" + domain, EmailAddress.normalize(" Learner+Study@" + domain.toUpperCase() + " "));
        }
    }

    @Test
    void rejectsDisplayNamesHeaderInjectionAndOversizedAddresses() {
        for (String address : new String[]{"", "invalid", "Name <a@example.test>",
                "a@example.test\r\nBcc:another@example.test", "a".repeat(101) + "@example.test"}) {
            assertThrows(BusinessException.class, () -> EmailAddress.normalize(address));
        }
    }
}
