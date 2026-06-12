package com.example.learning.security;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 当前登录用户工具。
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static AuthUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthUser authUser) {
            return authUser;
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }

    public static Long currentUserId() {
        return currentUser().id();
    }
}
