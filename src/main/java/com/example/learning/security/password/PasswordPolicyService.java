package com.example.learning.security.password;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import me.gosimple.nbvcxz.Nbvcxz;
import me.gosimple.nbvcxz.resources.Configuration;
import me.gosimple.nbvcxz.resources.ConfigurationBuilder;
import me.gosimple.nbvcxz.scoring.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Slf4j
@Service
public class PasswordPolicyService {

    public static final String ALLOWED_SYMBOLS = "#&_";
    public static final String CHARACTER_RULE_MESSAGE = "仅允许字母、数字及特定字符#&_";
    private static final Pattern ALLOWED_PATTERN = Pattern.compile("^[A-Za-z0-9#&_]+$");
    private final PasswordPolicyProperties properties;
    private final PwnedPasswordClient pwnedPasswordClient;
    private final PasswordBlocklist passwordBlocklist;
    private final PasswordContextTerms passwordContextTerms;

    @Autowired
    public PasswordPolicyService(PasswordPolicyProperties properties, PwnedPasswordClient pwnedPasswordClient,
                                 PasswordBlocklist passwordBlocklist, PasswordContextTerms passwordContextTerms) {
        this.properties = properties;
        this.pwnedPasswordClient = pwnedPasswordClient;
        this.passwordBlocklist = passwordBlocklist;
        this.passwordContextTerms = passwordContextTerms;
    }

    /** 保留原构造器，避免既有纯单元测试被不相关资源加载影响。 */
    public PasswordPolicyService(PasswordPolicyProperties properties, PwnedPasswordClient pwnedPasswordClient) {
        this(properties, pwnedPasswordClient, PasswordBlocklist.emptyForTests(), PasswordContextTerms.emptyForTests());
    }

    public void validateUserPassword(String password, String username, String nickname) {
        validateUserPassword(password, username, nickname, null);
    }

    public void validateUserPassword(String password, String username, String nickname, String email) {
        validate(password, accountContext(username, nickname, email), false);
    }

    public void validatePrivilegedPassword(String password, String username) {
        validatePrivilegedPassword(password, username, null, null);
    }

    public void validatePrivilegedPassword(String password, String username, String nickname, String email) {
        validate(password, accountContext(username, nickname, email), true);
    }

    private void validate(String password, PasswordAccountContext account, boolean privileged) {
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

        if (passwordBlocklist.contains(password)) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_COMMON);
        }
        if (containsAccountInfo(password, account.username())
                || containsAccountInfo(password, account.nickname())
                || containsAccountInfo(password, emailLocalPart(account.email()))
                || account.productTerms().stream().anyMatch(term -> containsAccountInfo(password, term))) {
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
        return PasswordBlocklist.comparisonValues(accountValue).stream()
                .filter(value -> value.codePointCount(0, value.length()) >= 3)
                .anyMatch(accountComparison -> PasswordBlocklist.comparisonValues(password).stream()
                        .anyMatch(passwordComparison -> passwordComparison.contains(accountComparison)));
    }

    private String emailLocalPart(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }

    private PasswordAccountContext accountContext(String username, String nickname, String email) {
        return new PasswordAccountContext(username, nickname, email, passwordContextTerms.terms());
    }
}
