package com.ieumtour.common.config;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.exception.ErrorCode;
import com.ieumtour.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * 보안 설정 — 세션 로그인 골격(AGENTS.md 「로그인·보안」).
 *
 * <ul>
 *   <li>관리자 API({@code /api/admin/**})는 관리자 역할(ADMIN)만 부를 수 있다. 그 밖의 주소는 누구나 부른다.
 *       회원만 부르는 API가 생기면 그 영역 PR에서 줄을 더한다.
 *   <li>로그인: {@code POST /api/admin/login}에 폼 값 {@code username}·{@code password}를 보낸다. 맞으면 서버 세션에 로그인
 *       정보를 담고 브라우저는 세션 쿠키(JSESSIONID)를 받는다. 로그아웃: {@code POST /api/admin/logout}.
 *       [가정] 주소·응답 모양은 관리자 로그인 명세(A-01, 콘텐츠·운영 영역)를 쓸 때 맞춘다.
 *   <li>로그인이 필요하면 401, 권한이 없으면 403을 공통 응답 형식으로 보낸다. 로그인 화면으로 넘기지(redirect) 않는다 —
 *       화면은 React가 그린다.
 *   <li>CSRF: 세션 쿠키로 로그인하므로 막는다. 서버가 {@code XSRF-TOKEN} 쿠키를 주고, 화면은 GET이 아닌 요청에 그 값을
 *       {@code X-XSRF-TOKEN} 머리글로 함께 보낸다.
 * </ul>
 *
 * <p>Legacy와 다른 점: security-context.xml 의 {@code <security:http>}를 Java 메서드로 쓴다. 로그인 성공·실패 때 JSP 화면으로
 * 넘기는 대신 JSON을 쓴다. 화면은 Vite 프록시로 서버를 같은 주소처럼 부르므로 CORS 설정은 두지 않는다.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JsonMapper jsonMapper;

    /** 주소별 권한, 로그인·로그아웃, 401·403 응답, CSRF를 정한다. */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .anyRequest().permitAll());

        // loginPage 를 정하면 Spring Security가 만드는 기본 로그인 화면(/login)이 생기지 않는다.
        http.formLogin(form -> form
                .loginPage("/api/admin/login")
                .loginProcessingUrl("/api/admin/login")
                .successHandler((request, response, authentication) -> write(response, HttpStatus.OK, ApiResponse.ok()))
                .failureHandler((request, response, exception) -> writeError(response, CommonErrorCode.LOGIN_FAILED))
                .permitAll());

        // CSRF 토큰을 담는 쿠키(XSRF-TOKEN) 저장소. csrf.spa()가 쓰는 것과 같은 설정이고, 로그아웃 때 새 토큰을 주려고 직접 만든다.
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();

        // 로그아웃은 XSRF-TOKEN 쿠키를 지운다. 화면이 GET 없이 바로 다시 로그인해도 403이 나지 않게 새 토큰을 같이 준다.
        http.logout(logout -> logout
                .logoutUrl("/api/admin/logout")
                .logoutSuccessHandler((request, response, authentication) -> {
                    csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
                    write(response, HttpStatus.OK, ApiResponse.ok());
                }));

        http.exceptionHandling(exception -> exception
                .authenticationEntryPoint((request, response, e) -> writeError(response, CommonErrorCode.UNAUTHORIZED))
                .accessDeniedHandler((request, response, e) -> writeError(response, CommonErrorCode.FORBIDDEN)));

        // 로그인 뒤 원래 화면 주소로 돌려보내는 기능(서버가 화면을 그릴 때 쓰던 것)은 쓰지 않는다.
        http.requestCache(cache -> cache.disable());

        http.csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository));
        // 토큰은 누가 꺼내야 쿠키로 써진다. 화면이 첫 GET 요청부터 XSRF-TOKEN 쿠키를 받도록 요청마다 미리 꺼낸다.
        http.addFilterAfter(
                (request, response, chain) -> {
                    CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
                    if (csrfToken != null) {
                        csrfToken.getToken();
                    }
                    chain.doFilter(request, response);
                },
                CsrfFilter.class);

        return http.build();
    }

    /**
     * 개발용 관리자 계정 하나를 메모리에 둔다(.env 의 DEV_ADMIN_USERNAME·DEV_ADMIN_PASSWORD). 값이 비면 계정이 없다.
     * 관리자 계정 표가 생기면 콘텐츠·운영 영역이 그 표를 읽는 UserDetailsService 로 바꾸고 이 메서드를 지운다.
     */
    @Bean
    UserDetailsService userDetailsService(
            @Value("${app.dev-admin.username}") String username,
            @Value("${app.dev-admin.password}") String password,
            PasswordEncoder passwordEncoder) {
        if (username.isBlank() || password.isBlank()) {
            return new InMemoryUserDetailsManager();
        }
        return new InMemoryUserDetailsManager(User.withUsername(username)
                .password(passwordEncoder.encode(password))
                .roles("ADMIN")
                .build());
    }

    /** 비밀번호를 BCrypt로 해시한다. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** 실패 응답을 공통 형식으로 쓴다. Security 필터는 컨트롤러 앞이라 GlobalExceptionHandler 를 거치지 않는다. */
    private void writeError(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        write(response, errorCode.status(), ApiResponse.fail(errorCode.code(), errorCode.message()));
    }

    /** 응답 본문에 JSON을 쓴다. */
    private void write(HttpServletResponse response, HttpStatus status, ApiResponse<?> body) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getOutputStream(), body);
    }
}
