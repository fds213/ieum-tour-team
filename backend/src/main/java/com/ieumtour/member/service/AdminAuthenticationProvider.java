package com.ieumtour.member.service;

import com.ieumtour.member.service.AdminAuthService.LoginResult;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 관리자 로그인 확인기(이슈 #47 1). 폼 로그인({@code POST /api/admin/login})의 아이디·비밀번호로 {@link AdminAuthService#login}을
 * 부르고, 그 트랜잭션이 끝난(커밋된) 뒤에 결과를 보고 성공이면 로그인 정보를, 아니면 로그인 실패(→ 401 LOGIN_FAILED)를 돌려준다.
 *
 * <ul>
 *   <li>스프링 빈 하나로만 둔다. 빈이 하나면 Spring Security가 로그인 관리자에 넣고, Spring Boot는 기본 계정(user)을 만들지 않는다.
 *       {@code SecurityConfig}에서 {@code http.authenticationProvider(…)}로 또 넣지 않는다 — 두 곳에 있으면 틀린 비밀번호일 때
 *       바깥 관리자가 이 확인기를 한 번 더 불러 틀린 횟수가 두 번 오른다.
 *   <li>응답 시간 맞추기: 비밀번호를 견주지 않은 실패(없는 아이디·잠김·사용 중지·SUPER가 아닌 역할·기간이 지난 임시 비밀번호)도 서버가
 *       켜질 때 만든 가짜 해시와 한 번 견준다(member.md 1.3). 트랜잭션이 끝나 행 잠금을 푼 뒤에 하므로, 잠긴 계정에 몰린 요청이 잠금을 오래 잡지 않는다.
 * </ul>
 *
 * <p>Legacy와 다른 점: security-context.xml 의 {@code <authentication-provider>}·{@code <user-service>} 대신 이 클래스가 계정
 * 표를 읽는다. 기본 확인기({@code DaoAuthenticationProvider})는 틀린 횟수를 차례로 세지 못해 쓰지 않는다.
 */
@Slf4j
@Component
public class AdminAuthenticationProvider implements AuthenticationProvider {

    private final AdminAuthService adminAuthService;
    private final PasswordEncoder passwordEncoder;

    /** 비밀번호를 견주지 않은 실패에서 시간을 맞추려고 견줄 가짜 해시. 서버가 켜질 때 같은 BCrypt 설정으로 만든다. */
    private final String dummyHash;

    /** 서비스와 비밀번호 확인기를 받고, 가짜 해시를 만든다. */
    public AdminAuthenticationProvider(AdminAuthService adminAuthService, PasswordEncoder passwordEncoder) {
        this.adminAuthService = adminAuthService;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** 아이디·비밀번호를 확인한다. 실패의 이유는 응답에 드러내지 않는다(모두 같은 예외). */
    @Override
    public Authentication authenticate(Authentication authentication) {
        String loginId = authentication.getName();
        String password = Objects.toString(authentication.getCredentials(), "");
        if (password.isEmpty()) {
            // 빈 비밀번호는 BCrypt가 견주지 않고 바로 거짓이라, 계정을 찾으면 있는 아이디만 횟수 기록 시간이 더 든다.
            // 계정을 찾지 않고 누구에게나 같은 실패로 끝낸다(틀린 횟수로 세지 않는다). 화면도 빈 칸을 보내기 전에 막는다.
            throw new BadCredentialsException("로그인 실패");
        }
        if (loginId.indexOf('\0') >= 0) {
            // PostgreSQL 글에는 NUL 글자가 들어갈 수 없어 그런 아이디의 계정은 없다. DB에 보내면 오류(500)가 나므로 없는 아이디처럼 끝낸다.
            passwordEncoder.matches(password, dummyHash);
            throw new BadCredentialsException("로그인 실패");
        }
        LoginResult result;
        try {
            result = adminAuthService.login(loginId, password);
        } catch (PessimisticLockingFailureException e) {
            // 계정 행을 3초 안에 잠그지 못했다. 비밀번호를 견주지 않고 틀린 횟수도 그대로다(member.md 1.3).
            log.warn("관리자 계정 행을 잠그지 못해 로그인을 거절했습니다");
            throw new BadCredentialsException("로그인 실패");
        }
        switch (result.outcome()) {
            case SUCCESS -> {
                return result.loginAdmin().toAuthentication();
            }
            case NOT_FOUND, NOT_ALLOWED -> passwordEncoder.matches(password, dummyHash);
            case WRONG_PASSWORD -> {
                // 서비스가 이미 실제 해시와 견줬다.
            }
        }
        throw new BadCredentialsException("로그인 실패");
    }

    /** 폼 로그인이 만드는 아이디·비밀번호 인증만 다룬다. */
    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
