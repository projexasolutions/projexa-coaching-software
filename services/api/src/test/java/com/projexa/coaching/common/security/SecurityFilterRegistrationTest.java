package com.projexa.coaching.common.security;

import com.projexa.coaching.auth.security.JwtAuthenticationFilter;
import com.projexa.coaching.auth.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

class SecurityFilterRegistrationTest {

    @Test
    void jwtFilterIsNotRegisteredOutsideTheSecurityChain() {
        SecurityConfig config = new SecurityConfig();
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(
            mock(JwtService.class), mock(JdbcTemplate.class)
        );

        FilterRegistrationBean<JwtAuthenticationFilter> registration =
            config.jwtAuthenticationFilterRegistration(filter);

        assertFalse(registration.isEnabled());
    }

    @Test
    void authRateLimitFilterIsNotRegisteredOutsideTheSecurityChain() {
        SecurityConfig config = new SecurityConfig();
        AuthRateLimitFilter filter = new AuthRateLimitFilter(mock(StringRedisTemplate.class));

        FilterRegistrationBean<AuthRateLimitFilter> registration =
            config.authRateLimitFilterRegistration(filter);

        assertFalse(registration.isEnabled());
    }
}
