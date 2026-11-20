package com.example.learning.user.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import java.util.Locale;

/** One canonical representation for registration, binding, login and recovery. */
public final class EmailAddress {
    private EmailAddress() { }

    public static String normalize(String value) {
        String email = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        try {
            if (email.length() > 100 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                throw new AddressException();
            }
            InternetAddress parsed = new InternetAddress(email, true);
            parsed.validate();
            if (!email.equals(parsed.getAddress())) throw new AddressException();
        } catch (AddressException exception) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请输入有效的邮箱地址（最长100个字符）");
        }
        return email;
    }
}
