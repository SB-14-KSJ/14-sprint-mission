package com.sprint.mission.discodeit.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtLogoutHandler implements LogoutHandler {

    private final JwtTokenProvider jwtTokenProvider;
    private final JwtRegistry jwtRegistry;

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response,
        Authentication authentication) {
        // 1. 서버에 등록된 리프레시 토큰 폐기 (쿠키를 탈취당해도 재사용 불가)
        String refreshToken = resolveRefreshToken(request);
        if (refreshToken != null
            && jwtTokenProvider.validateToken(refreshToken, JwtTokenProvider.REFRESH)) {
            jwtRegistry.consume(jwtTokenProvider.getTokenId(refreshToken));
        }

        // 2. 쿠키 삭제: 같은 이름과 path로 maxAge=0
        Cookie expiredCookie = new Cookie(JwtLoginSuccessHandler.REFRESH_TOKEN_COOKIE_NAME, null);
        expiredCookie.setHttpOnly(true);
        expiredCookie.setPath("/");
        expiredCookie.setMaxAge(0);
        response.addCookie(expiredCookie);

        log.debug("로그아웃 처리 완료: 리프레시 토큰 쿠키 삭제");
    }

    private String resolveRefreshToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (JwtLoginSuccessHandler.REFRESH_TOKEN_COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}