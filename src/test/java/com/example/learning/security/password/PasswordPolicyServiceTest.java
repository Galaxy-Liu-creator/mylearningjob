package com.example.learning.security.password;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PasswordPolicyServiceTest {

    private PasswordPolicyService service;

    @BeforeEach
    void setUp() {
        PasswordPolicyProperties properties = new PasswordPolicyProperties();
        properties.setPwnedCheckEnabled(false);
        properties.setNormalMinEntropy(20);
        properties.setPrivilegedMinEntropy(30);
        service = new PasswordPolicyService(properties, mock(PwnedPasswordClient.class));
    }

    @Test
    void acceptsOnlyLettersDigitsAndThreeAllowedSymbols() {
        assertDoesNotThrow(() -> service.validateUserPassword(
                "NorthStar#River_2026&Oak", "galaxy", null));
    }

    @Test
    void rejectsChineseCharacters() {
        assertErrorCode("中文Password#2026", ErrorCode.PASSWORD_INVALID_CHARACTERS);
    }

    @Test
    void rejectsUnlistedPunctuationAndWhitespace() {
        assertErrorCode("NorthStar!2026", ErrorCode.PASSWORD_INVALID_CHARACTERS);
        assertErrorCode("North Star#2026", ErrorCode.PASSWORD_INVALID_CHARACTERS);
        assertErrorCode("NorthStar@2026", ErrorCode.PASSWORD_INVALID_CHARACTERS);
    }

    @Test
    void returnsTheUnifiedCharacterRuleMessage() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.validateUserPassword("NorthStar!2026", "galaxy", null));

        assertEquals("仅允许字母、数字及特定字符#&_", exception.getMessage());
    }

    @Test
    void enforcesLengthBoundaries() {
        PasswordPolicyProperties boundary = new PasswordPolicyProperties();
        boundary.setPwnedCheckEnabled(false);
        boundary.setNormalMinEntropy(0);
        PasswordPolicyService boundaryService = new PasswordPolicyService(boundary, mock(PwnedPasswordClient.class));
        assertEquals(ErrorCode.PASSWORD_TOO_SHORT, assertThrows(BusinessException.class,
                () -> boundaryService.validateUserPassword("Abcdef#1234", null, null)).getErrorCode());
        assertDoesNotThrow(() -> boundaryService.validateUserPassword("Abcdef#12345", null, null));
        assertEquals(ErrorCode.PASSWORD_TOO_LONG, assertThrows(BusinessException.class,
                () -> boundaryService.validateUserPassword("A".repeat(129), null, null)).getErrorCode());
    }

    @Test
    void ordinaryUserFailsOpenButPrivilegedUserFailsClosed() {
        PasswordPolicyProperties policy = new PasswordPolicyProperties();
        policy.setNormalMinEntropy(0);
        policy.setPrivilegedMinEntropy(0);
        policy.setPwnedCheckEnabled(true);
        policy.setPrivilegedFailClosed(true);
        PwnedPasswordClient client = mock(PwnedPasswordClient.class);
        when(client.isCompromised("NorthStar#River_2026&Oak")).thenThrow(new IllegalStateException("offline"));
        PasswordPolicyService checked = new PasswordPolicyService(policy, client);
        assertDoesNotThrow(() -> checked.validateUserPassword("NorthStar#River_2026&Oak", null, null));
        assertEquals(ErrorCode.PASSWORD_CHECK_TEMPORARILY_UNAVAILABLE, assertThrows(BusinessException.class,
                () -> checked.validatePrivilegedPassword("NorthStar#River_2026&Oak", null)).getErrorCode());
    }

    @Test
    void rejectsLeetNormalizedUsernameAndEmailLocalPart() {
        BusinessException usernameException = assertThrows(BusinessException.class,
                () -> service.validateUserPassword("M4r1a#River_2026&Oak", "maria", null, null));
        assertEquals(ErrorCode.PASSWORD_CONTAINS_ACCOUNT_INFO, usernameException.getErrorCode());

        BusinessException emailException = assertThrows(BusinessException.class,
                () -> service.validateUserPassword("R0b#River_2026&Oak", null, null, "rob@example.test"));
        assertEquals(ErrorCode.PASSWORD_CONTAINS_ACCOUNT_INFO, emailException.getErrorCode());
    }

    @Test
    void rejectsProductTermsAndTheirLeetOrSeparatorVariants() {
        PasswordPolicyProperties policy = new PasswordPolicyProperties();
        policy.setPwnedCheckEnabled(false);
        policy.setNormalMinEntropy(0);
        PasswordPolicyService branded = new PasswordPolicyService(policy, mock(PwnedPasswordClient.class),
                PasswordBlocklist.emptyForTests(), new PasswordContextTerms(java.util.List.of("Learning", "EliteAcademy")));

        assertEquals(ErrorCode.PASSWORD_CONTAINS_ACCOUNT_INFO, assertThrows(BusinessException.class,
                () -> branded.validateUserPassword("Learning#2026_River", null, null)).getErrorCode());
        assertEquals(ErrorCode.PASSWORD_CONTAINS_ACCOUNT_INFO, assertThrows(BusinessException.class,
                () -> branded.validateUserPassword("3l1t3_Acad3my#2026", null, null)).getErrorCode());
        assertEquals(ErrorCode.PASSWORD_CONTAINS_ACCOUNT_INFO, assertThrows(BusinessException.class,
                () -> branded.validateUserPassword("Learnin9#2026_River", null, null)).getErrorCode());
        assertEquals(ErrorCode.PASSWORD_CONTAINS_ACCOUNT_INFO, assertThrows(BusinessException.class,
                () -> branded.validateUserPassword("1earning#2026_River", null, null)).getErrorCode());
    }

    private void assertErrorCode(String password, ErrorCode expected) {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.validateUserPassword(password, "galaxy", null));
        assertEquals(expected, exception.getErrorCode());
    }
}
