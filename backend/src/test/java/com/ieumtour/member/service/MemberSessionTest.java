package com.ieumtour.member.service;

import static com.ieumtour.member.entity.MemberSocialAccount.Provider.*;
import static org.assertj.core.api.Assertions.*;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({TestcontainersConfig.class, MovableClockConfig.class})
class MemberSessionTest {
    @Autowired MemberService members;
    @Autowired MemberSessions sessions;
    @Autowired MovableClockConfig.MovableClock clock;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate db;
    final MockHttpSession session = new MockHttpSession();

    /** 이 시험이 실제 커밋한 계정과 시계를 정리한다. */
    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        clock.reset();
        db.update("delete from member_social_account where member_id in (select id from member where name='세션시험')");
        db.update("delete from member where name='세션시험'");
    }

    @Test
    @DisplayName("다른 탭이 먼저 세션을 끝내거나 교체하면 이전 세션의 작업을 실행하지 않는다")
    void endedSession() throws Exception {
        var request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession());
        var response = new MockHttpServletResponse();
        jakarta.servlet.FilterChain unexpected = (req, res) -> fail("끝난 세션을 사용했다");
        assertThat(MemberSessions.withCurrent(session, request, response, unexpected)).isFalse();
        session.invalidate();
        assertThat(MemberSessions.withCurrent(session, request, response, unexpected)).isFalse();
    }

    @Test
    @DisplayName("다른 탭에서 새로 로그인하면 이전 가입 양식은 쓸 수 없고 현재 계정은 바뀌지 않는다")
    void differentTabs() {
        sessions.begin(session, KAKAO, "123");
        String old = sessions.form(session).signupId();
        sessions.begin(session, NAVER, "456");
        assertThatThrownBy(() -> sessions.account(session, old))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.MEMBER_SIGNUP_EXPIRED));
        var current = sessions.account(session, sessions.form(session).signupId());
        assertThat(current.form().provider()).isEqualTo(NAVER);
        assertThat(current.userId()).isEqualTo("456");
        MemberSessions.clear(session);
        assertThatThrownBy(() -> sessions.account(session, current.form().signupId()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("가입 양식을 다시 읽어도 처음부터 10분이 지나면 만료된다")
    void deadline() {
        sessions.begin(session, GOOGLE, "123");
        clock.advance(Duration.ofSeconds(599));
        String id = sessions.form(session).signupId();
        clock.advance(Duration.ofSeconds(1));
        assertThatThrownBy(() -> sessions.account(session, id)).isInstanceOf(BusinessException.class);
        assertThat(session.getAttributeNames().hasMoreElements()).isFalse();
    }

    @Test
    @DisplayName("가입 트랜잭션 밖에서는 저장할 수 없고 후속 작업이 실패하면 회원도 연결도 남지 않는다")
    void rollback() {
        assertThatThrownBy(() -> members.createLinked(KAKAO, "123", "세션시험", "01000000000"))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> tx.executeWithoutResult(t -> {
            members.createLinked(KAKAO, "123", "세션시험", "01000000000");
            throw new IllegalStateException("후속 작업 실패");
        })).isExactlyInstanceOf(IllegalStateException.class).hasMessage("후속 작업 실패");
        assertThat(members.login(KAKAO, "123")).isEmpty();
        assertThat(count()).isZero();
    }

    /** 연결 실패로 회원만 남은 경우도 센다. */
    private int count() {
        return db.queryForObject("select count(*) from member where name='세션시험'", Integer.class);
    }

    @Test
    @DisplayName("같은 계정으로 동시에 가입하면 하나만 저장되고 다른 요청은 중복으로 끝난다")
    void concurrentSignup() throws Exception {
        var start = new CyclicBarrier(2);
        Callable<String> signup = () -> {
            start.await(10, TimeUnit.SECONDS);
            try {
                create();
                return "가입";
            } catch (BusinessException e) {
                return e.getErrorCode().code();
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(signup);
            var second = pool.submit(signup);
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("가입", "MEMBER_ALREADY_REGISTERED");
        }
        assertThat(count()).isOne();
        assertThat(members.login(KAKAO, "123")).isPresent();
        assertThat(members.login(NAVER, "123")).isEmpty();
    }

    /** 실제 가입과 같이 하나의 트랜잭션에서 회원과 소셜 계정을 연결한다. */
    private long create() {
        return tx.execute(t -> members.createLinked(KAKAO, "123", "세션시험", "01000000000"));
    }

    @Test
    @DisplayName("사용이 중지되면 이미 로그인했어도 내 정보 조회와 재로그인이 모두 막힌다")
    void disabled() throws Exception {
        long id = create();
        var login = members.login(KAKAO, "123").orElseThrow();
        assertThat(login.id()).isEqualTo(id);
        db.update("update member set status='DISABLED' where id=?", id);
        assertThatThrownBy(() -> members.login(KAKAO, "123"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UNAUTHORIZED));
        assertThat(check(login, "GET", "/api/me")).isEqualTo(401);
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    @DisplayName("로그인 후 12시간이 지나면 신청을 비회원으로 넘기지 않고 세션을 끝낸다")
    void lifetime() throws Exception {
        create();
        var login = members.login(KAKAO, "123").orElseThrow();
        clock.advance(Duration.ofHours(11));
        assertThat(check(login, "GET", "/api/me")).isEqualTo(204);
        clock.advance(Duration.ofHours(1));
        assertThat(check(login, "POST", "/api/reservations")).isEqualTo(401);
        assertThat(session.isInvalid()).isTrue();
    }

    /** 세션에 남은 로그인으로 요청하여 필터를 지났는지 확인한다. */
    private int check(MemberService.LoginMember login, String method, String path) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(login, null, List.of()));
        var request = new MockHttpServletRequest(method, path);
        request.setSession(session);
        var response = new MockHttpServletResponse();
        var filter = new MemberSessionFilter(members, sessions, clock, (res, e) -> res.setStatus(e.status().value()), false);
        filter.doFilter(request, response, (req, res) -> response.setStatus(204));
        return response.getStatus();
    }
}
