package com.example.learning.security.password;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import me.gosimple.nbvcxz.Nbvcxz;
import me.gosimple.nbvcxz.resources.Configuration;
import me.gosimple.nbvcxz.resources.ConfigurationBuilder;
import me.gosimple.nbvcxz.scoring.Result;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@Service
public class PasswordPolicyService {

    public static final String ALLOWED_SYMBOLS = "#&_";
    public static final String CHARACTER_RULE_MESSAGE = "仅允许字母、数字及特定字符#&_";
    private static final Pattern ALLOWED_PATTERN = Pattern.compile("^[A-Za-z0-9#&_]+$");
    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "password", "password1", "password123", "passw0rd", "qwerty123",
            "123456789012", "admin123456", "abc123456789", "letmein123456"
    );

    private final PasswordPolicyProperties properties;
    private final PwnedPasswordClient pwnedPasswordClient;

    public PasswordPolicyService(PasswordPolicyProperties properties, PwnedPasswordClient pwnedPasswordClient) {
        this.properties = properties;
        this.pwnedPasswordClient = pwnedPasswordClient;
    }

    public void validateUserPassword(String password, String username, String nickname) {
        validate(password, username, nickname, false);
    }

    public void validatePrivilegedPassword(String password, String username) {
        validate(password, username, null, true);
    }

    private void validate(String password, String username, String nickname, boolean privileged) {
        int length = password == null ? 0 : password.codePointCount(0, password.length());
        if (length < properties.getMinLength()) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_SHORT);
        }
        if (length > properties.getMaxLength()) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_LONG);
        }
        if (!ALLOWED_PATTERN.matcher(password).matches()) {
            throw new BusinessException(ErrorCode.PASSWORD_INVALID_CHARACTERS,
                    CHARACTER_RULE_MESSAGE);
        }

        String normalized = password.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(normalized)) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_COMMON);
        }
        if (containsAccountInfo(normalized, username) || containsAccountInfo(normalized, nickname)) {
            throw new BusinessException(ErrorCode.PASSWORD_CONTAINS_ACCOUNT_INFO);
        }

        double minimumEntropy = privileged
                ? properties.getPrivilegedMinEntropy()
                : properties.getNormalMinEntropy();
        Configuration configuration = new ConfigurationBuilder()
                .setMinimumEntropy(minimumEntropy)
                .createConfiguration();
        Result result = new Nbvcxz(configuration).estimate(password);
        if (!result.isMinimumEntropyMet()) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_WEAK);
        }

        if (!properties.isPwnedCheckEnabled()) {
            return;
        }
        try {
            if (pwnedPasswordClient.isCompromised(password)) {
                throw new BusinessException(ErrorCode.PASSWORD_COMPROMISED);
            }
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            if (privileged && properties.isPrivilegedFailClosed()) {
                throw new BusinessException(ErrorCode.PASSWORD_CHECK_TEMPORARILY_UNAVAILABLE);
            }
            log.warn("Pwned Passwords 检查暂时不可用，普通账号使用本地策略降级放行: {}",
                    e.getClass().getSimpleName());
        }
    }

    private boolean containsAccountInfo(String password, String accountValue) {
        if (accountValue == null || accountValue.isBlank()) {
            return false;
        }
        String normalized = accountValue.trim().toLowerCase(Locale.ROOT);
        return normalized.codePointCount(0, normalized.length()) >= 3 && password.contains(normalized);
    }
}
