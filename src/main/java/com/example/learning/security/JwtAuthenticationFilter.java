package com.example.learning.security;

import com.example.learning.common.result.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import com.example.learning.security.session.SessionVersionService;
import com.example.learning.security.session.AuthSessionService;

import java.io.IOException;
import java.util.List;

/**
 * JWT 认证过滤器：解析 Bearer accessToken → 校验黑名单 → 构造 Authentication。
 * 过期/非法不在过滤器内直接响应，而是记录到 request attribute，
 * 由 RestAuthenticationEntryPoint 按契约输出 40101 / 40100。
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** request attribute：认证失败的契约错误码 */
    public static final String AUTH_ERROR_ATTRIBUTE = "AUTH_ERROR_CODE";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklist tokenBlacklist;
    private final UserRepository userRepository;
    private final SessionVersionService sessionVersionService;
    private final AuthSessionService authSessionService;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider, TokenBlacklist tokenBlacklist,
                                   UserRepository userRepository, SessionVersionService sessionVersionService,
                                   AuthSessionService authSessionService) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklist = tokenBlacklist;
        this.userRepository = userRepository;
        this.sessionVersionService = sessionVersionService;
        this.authSessionService = authSessionService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            try {
                Claims claims = jwtTokenProvider.parse(token);
                if (!JwtTokenProvider.TYPE_ACCESS.equals(claims.get(JwtTokenProvider.CLAIM_TYPE, String.class))
                        || tokenBlacklist.contains(claims.getId())) {
                    request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.UNAUTHORIZED);
                } else {
                    String role = claims.get(JwtTokenProvider.CLAIM_ROLE, String.class);
                    Long uid = jwtTokenProvider.getUid(claims);
                    String sid = jwtTokenProvider.getSessionId(claims);
                    User user = uid == null ? null : userRepository.findById(uid).orElse(null);
                    long currentVersion = user == null ? 0L : sessionVersionService.currentVersion(user);
                    boolean userInvalid = user == null
                            || user.getStatus() == null || user.getStatus() == 0
                            || Integer.valueOf(1).equals(user.getDeleted())
                            || !user.getRole().equals(role)
                            || jwtTokenProvider.getSessionVersion(claims) != currentVersion
                            || sid == null || !authSessionService.isActive(sid, uid);
                    if (userInvalid) {
                        request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.UNAUTHORIZED);
                        filterChain.doFilter(request, response);
                        return;
                    }
                    AuthUser principal = new AuthUser(
                            uid,
                            claims.getSubject(),
                            role,
                            claims.getId(),
                            claims.getExpiration().toInstant(),
                            sid);
                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            principal, token, List.of(new SimpleGrantedAuthority(role)));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                    if (Boolean.TRUE.equals(user.getMustChangePassword()) && !allowedWhilePasswordChangeRequired(request)) {
                        SecurityContextHolder.clearContext();
                        SecurityResponseWriter.write(response, ErrorCode.MUST_CHANGE_PASSWORD);
                        return;
                    }
                }
            } catch (ExpiredJwtException e) {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.TOKEN_EXPIRED);
            } catch (JwtException | IllegalArgumentException e) {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.UNAUTHORIZED);
            }
        }
        filterChain.doFilter(request, response);
    }

    private boolean allowedWhilePasswordChangeRequired(HttpServletRequest request) {
        String path = request.getRequestURI();
        return ("PUT".equals(request.getMethod()) && "/api/users/me/password".equals(path))
                || ("POST".equals(request.getMethod()) && "/api/auth/logout".equals(path))
                || "OPTIONS".equals(request.getMethod());
    }
}
