package com.ieumtour.common.security;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Getter;
import lombok.ToString;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;

/**
 * 로그인한 관리자 — 세션에 담기는 로그인 정보(이슈 #47 4). 관리자 API에서 지금 관리자의 번호가 필요하면
 * {@code @AuthenticationPrincipal LoginAdmin loginAdmin}으로 받아 {@link #getId()}를 쓴다(이슈 #40). 화면이 보낸 번호는 믿지 않는다.
 *
 * <ul>
 *   <li>값이 바뀌지 않는다. 세션에 담기므로 직렬화할 수 있다.
 *   <li>비밀번호 해시는 담지 않는다. 임시 비밀번호 여부처럼 바뀌는 값은 DB에서 다시 읽는다.
 *   <li>{@code sessionVersion}은 로그인할 때의 세션 판 번호다. 서버는 관리자 API 요청마다 DB의 번호와 견주어 다르면 세션을 끝낸다
 *       (docs/api/member.md 1.5).
 *   <li>{@code loggedInAt}은 비밀번호로 로그인한 시각이다. 서버는 관리자 API 요청마다 이 시각부터 정한 시간(절대 수명)이 지났는지 보고
 *       지났으면 세션을 끝낸다(member.md 1.1). 자기 비밀번호를 바꿔 로그인 정보를 새로 담을 때도 이 시각을 이어받는다.
 * </ul>
 */
@Getter
@ToString
public final class LoginAdmin implements Serializable {

    /** 로그인 시각을 더하며 2로 올렸다. 옛 모양으로 저장된 세션은 읽지 못해 다시 로그인한다(로그인 시각 없는 세션이 남지 않게). */
    @Serial
    private static final long serialVersionUID = 2L;

    /** 관리자 API를 통과하는 권한({@code hasRole("ADMIN")})과 계정의 역할. MVP는 모두 SUPER다(member.md 1.2). */
    private static final List<GrantedAuthority> AUTHORITIES =
            AuthorityUtils.createAuthorityList("ROLE_ADMIN", "ROLE_SUPER");

    private final Long id;
    private final String loginId;
    private final String name;
    private final int sessionVersion;
    private final Instant loggedInAt;

    /** 로그인한 관리자의 번호·아이디·이름, 그때의 세션 판 번호와 로그인한 시각으로 만든다. */
    public LoginAdmin(Long id, String loginId, String name, int sessionVersion, Instant loggedInAt) {
        this.id = id;
        this.loginId = loginId;
        this.name = name;
        this.sessionVersion = sessionVersion;
        this.loggedInAt = Objects.requireNonNull(loggedInAt, "loggedInAt");
    }

    /** 이 관리자로 로그인한 인증 정보를 만든다. 비밀번호는 담지 않는다. */
    public Authentication toAuthentication() {
        return UsernamePasswordAuthenticationToken.authenticated(this, null, AUTHORITIES);
    }
}
