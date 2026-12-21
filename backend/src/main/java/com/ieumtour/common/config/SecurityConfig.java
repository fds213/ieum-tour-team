package com.ieumtour.common.config;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.exception.ErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.service.AdminAuthService;
import com.ieumtour.member.service.AdminSessionFilter;
import com.ieumtour.member.service.MemberOAuth;
import com.ieumtour.member.service.MemberService;
import com.ieumtour.member.service.MemberSessionFilter;
import com.ieumtour.member.service.MemberSessions;
import com.ieumtour.member.service.MemberSocialLogin;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.web.util.HttpSessionMutexListener;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import tools.jackson.databind.json.JsonMapper;

/**
 * 보안 설정 — 세션 로그인(AGENTS.md 「로그인·보안」, 관리자 로그인 규칙은 docs/api/member.md 1장).
 *
 * <ul>
 *   <li>관리자 API({@code /api/admin/**})는 ADMIN, 내 정보({@code /api/me/**})는 MEMBER 권한으로 구분한다.
 *   <li>회원은 자체·소셜 로그인으로 회원 세션을 받는다. 처음 온 소셜 계정에는 가입 대기만 준다. 회원 전용 API와 예약 신청에서는
 *       {@code MemberSessionFilter}가 로그인 수명과 사용 중지, 세션 판 번호를 다시 본다. 가입 대기와 회원은
 *       {@code POST /api/members/logout}으로 세션을 끝낸다.
 *   <li>로그인: {@code POST /api/admin/login}에 폼 값 {@code username}·{@code password}를 보낸다. 확인은 관리자 계정 표를 읽는
 *       {@code member/service/AdminAuthenticationProvider}가 한다(빈으로 두면 Spring Security가 저절로 쓴다 — 여기서 또 넣지
 *       않는다). 맞으면 서버 세션에 로그인 정보({@code LoginAdmin})를 담고 브라우저는 세션 쿠키(JSESSIONID)를 받는다.
 *       로그아웃: {@code POST /api/admin/logout}.
 *   <li>관리자 API 요청마다 {@code AdminSessionFilter}가 로그인한 지 12시간이 지난 세션을 끝내고(401), 계정을 다시 읽어 사용 중지·판
 *       번호가 바뀐 세션도 끝내며(401), 임시 비밀번호를 바꾸기 전이면 막는다(403 ADMIN_PASSWORD_CHANGE_REQUIRED).
 *   <li>로그인이 필요하면 401, 권한이 없으면 403을 공통 응답 형식으로 보낸다. 로그인 화면으로 넘기지(redirect) 않는다 —
 *       화면은 React가 그린다.
 *   <li>CSRF: 세션 쿠키로 로그인하므로 막는다. 서버가 {@code XSRF-TOKEN} 쿠키를 주고, 화면은 GET이 아닌 요청에 그 값을
 *       {@code X-XSRF-TOKEN} 머리글로 함께 보낸다.
 *   <li>쿠키: 세션 쿠키와 {@code XSRF-TOKEN} 쿠키 모두 {@code SameSite=Lax}이고, https로 받은 요청이면 {@code Secure}다. 세션 쿠키의
 *       값과 https 판단(앞단 뒤에서 {@code X-Forwarded-Proto})은 application.yml 의 {@code server.…} 설정이 정한다(member.md 1.1).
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
    private final Clock clock;

    /**
     * 올린 그림 읽기({@code GET·HEAD /files/**}, common/controller/FileController)는 아래 설정보다 먼저 따로 본다. 로그인 없이
     * 누구나 읽고, CSRF 쿠키를 붙이지 않는다 — 누구나 같이 담아 두는(public) 응답이라 사람마다 다른 쿠키(XSRF-TOKEN)를 붙이면
     * 중간 저장소(CDN 등)를 거쳐 남에게 그대로 간다. 아래 설정의 {@code csrf.spa()}는 요청마다 토큰을 꺼내 쿠키를 쓰므로 따로 둔다.
     * CSRF 보호는 끄지 않고 기본값(토큰을 쓸 때만 꺼냄)으로 둔다 — GET·HEAD 라 토큰을 쓰지 않으니 쿠키가 생기지 않는다.
     */
    @Bean
    @Order(1)
    SecurityFilterChain fileFilterChain(HttpSecurity http) throws Exception {
        // HEAD 도 같은 응답 머리글로 답하므로 같이 본다
        http.securityMatcher(new OrRequestMatcher(
                        PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/files/**"),
                        PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.HEAD, "/files/**")))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .requestCache(cache -> cache.disable());
        return http.build();
    }

    /** 제공자 원본 인증은 세션에 저장하지 않는다. 성공 처리에서 회원 번호만 별도로 저장한다. */
    @Bean
    @Order(2)
    SecurityFilterChain socialLogin(HttpSecurity http, MemberOAuth oauth, MemberSocialLogin login) throws Exception {
        // 구글은 검증된 ID 토큰의 sub만 쓴다. 별도 프로필 조회는 하지 않는다.
        var oidc = new OidcUserService();
        oidc.setRetrieveUserInfo(request -> false);
        http.securityMatcher("/oauth2/**", "/login/oauth2/**")
                .requestCache(cache -> cache.disable())
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfCookies()))
                .addFilterBefore(login::guard, OAuth2AuthorizationRequestRedirectFilter.class)
                .oauth2Login(client -> client.loginPage("/login")
                        .authorizedClientRepository(oauth)
                        .userInfoEndpoint(info -> info.oidcUserService(oidc).userService(oauth.users()))
                        .tokenEndpoint(endpoint -> endpoint.accessTokenResponseClient(oauth.tokenClient()))
                        .authorizationEndpoint(endpoint -> endpoint.authorizationRequestRepository(login))
                        .successHandler(login::success)
                        .failureHandler((req, res, e) -> res.sendRedirect(MemberSocialLogin.FAILURE)));
        return http.build();
    }

    /**
     * 주소별 권한, 로그인·로그아웃, 세션 확인 필터, 401·403 응답, CSRF를 정한다. {@code AdminAuthService}는 생성자가 아니라 여기서
     * 받는다 — 그 서비스가 이 클래스의 {@code PasswordEncoder}를 쓰므로 생성자로 받으면 서로를 기다린다.
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AdminAuthService adminAuthService,
            MemberService members, MemberSessions sessions, Environment environment) throws Exception {
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/me/**").hasRole("MEMBER")
                .requestMatchers("/api/members/logout").denyAll()
                .anyRequest().permitAll());

        // loginPage 를 정하면 Spring Security가 만드는 기본 로그인 화면(/login)이 생기지 않는다.
        http.formLogin(form -> form
                .loginPage("/api/admin/login")
                .loginProcessingUrl("/api/admin/login")
                .successHandler((request, response, authentication) -> {
                    MemberSocialLogin.reset(request.getSession(false));
                    write(response, HttpStatus.OK, ApiResponse.ok());
                })
                .failureHandler((request, response, exception) -> writeError(response, CommonErrorCode.LOGIN_FAILED))
                .permitAll());

        // CSRF 토큰을 담는 쿠키(XSRF-TOKEN) 저장소. csrf.spa()가 쓰는 것과 같은 설정이고, 로그아웃 때 새 토큰을 주려고 직접 만든다.
        // 화면 스크립트가 값을 읽어 머리글에 넣으므로 HttpOnly가 아니다. SameSite는 세션 쿠키(application.yml)와 같게 Lax로 둔다.
        // Secure는 따로 정하지 않는다 — 저장소가 요청이 https일 때만 붙인다.
        CookieCsrfTokenRepository csrfTokenRepository = csrfCookies();

        // 로그아웃은 서버 세션을 끝내고 XSRF-TOKEN 쿠키를 지운다. 화면이 GET 없이 바로 다시 로그인해도 403이 나지 않게 새 토큰을 같이
        // 준다. 브라우저의 세션 쿠키(JSESSIONID — 이름을 바꾸는 설정은 없다)도 지운다. 세션을 찾지 못한 로그아웃에서도 지운다.
        var paths = PathPatternRequestMatcher.withDefaults();
        var adminLogout = paths.matcher(HttpMethod.POST, "/api/admin/logout");
        var memberLogout = paths.matcher(HttpMethod.POST, "/api/members/logout");
        // 로그인·가입 도중 다른 탭의 로그아웃이 세션을 먼저 지우지 않게 한다.
        var changes = new OrRequestMatcher(adminLogout, memberLogout,
                paths.matcher(HttpMethod.POST, "/api/admin/login"),
                paths.matcher(HttpMethod.POST, "/api/auth/login"),
                paths.matcher(HttpMethod.POST, "/api/members"),
                paths.matcher(HttpMethod.GET, "/api/members/signup-pending"),
                paths.matcher(HttpMethod.HEAD, "/api/members/signup-pending"));
        http.addFilterBefore((req, res, chain) -> {
            var request = (HttpServletRequest) req;
            var session = changes.matches(request) ? request.getSession(false) : null;
            if (session == null || !MemberSessions.withCurrent(session, request, (HttpServletResponse) res, chain)) {
                chain.doFilter(req, res);
            }
        }, LogoutFilter.class);
        http.logout(logout -> logout
                .logoutRequestMatcher(request -> {
                    var login = SecurityContextHolder.getContext().getAuthentication();
                    boolean member = login != null && login.getPrincipal() instanceof MemberService.LoginMember;
                    // A-01은 누구나 현재 세션을 끝낼 수 있다. 회원용 주소만 가입 대기·회원으로 한정한다.
                    return adminLogout.matches(request)
                            || (memberLogout.matches(request) && (member || sessions.waiting(request.getSession(false))));
                })
                .deleteCookies("JSESSIONID")
                .logoutSuccessHandler((request, response, authentication) -> {
                    csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
                    write(response, HttpStatus.OK, ApiResponse.ok());
                }));

        http.exceptionHandling(exception -> exception
                .authenticationEntryPoint((request, response, e) -> writeError(response, CommonErrorCode.UNAUTHORIZED))
                .accessDeniedHandler((request, response, e) -> writeError(response, CommonErrorCode.FORBIDDEN)));

        // 관리자 권한으로 통과한 요청만 보도록 주소별 권한 확인 뒤에 둔다. 빈이 아니라 여기서 만든다(AdminSessionFilter 주석).
        http.addFilterAfter(new AdminSessionFilter(adminAuthService, clock, this::writeError), AuthorizationFilter.class);
        boolean resetEnabled = Arrays.asList(environment.getActiveProfiles()).contains("fake-accounts")
                && "true".equals(environment.getProperty("ieum.test-password-reset-enabled"));
        http.addFilterAfter(new MemberSessionFilter(members, sessions, clock, this::writeError, resetEnabled),
                AuthorizationFilter.class);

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

    /** 서블릿이 다른 세션 래퍼를 주더라도 동일한 잠금을 공유한다. */
    @Bean
    HttpSessionMutexListener sessionMutexListener() {
        return new HttpSessionMutexListener();
    }

    /** 관리자·소셜·자체 로그인에서 같은 쿠키 설정으로 CSRF 값을 교체한다. */
    @Bean
    CookieCsrfTokenRepository csrfCookies() {
        var cookies = CookieCsrfTokenRepository.withHttpOnlyFalse();
        cookies.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return cookies;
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
