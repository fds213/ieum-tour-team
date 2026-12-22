package com.ieumtour.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "ieum.card-payment.check-enabled=false",
        "server.address=127.0.0.1", "TOSS_TEST_CLIENT_KEY=test_ck_fake", "TOSS_TEST_SECRET_KEY=test_sk_fake"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/reservation/apply-fixtures.sql"}, statements = """
        insert into member (id, name, phone) values (71, '하나', '01000000000'), (72, '둘', '01000000000');
        insert into reservation (id, reservation_no, product_id, departure_id, channel, payment_plan, payment_method,
            booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant, total_amount, deposit_amount,
            deposit_due_at, balance_due_at)
        select n, 'IE-261201-TEST'||n, 401, 4001, 'WEB', 'DEPOSIT', 'CARD', '시험', '01000000000',
            'test@example.test', 1, 0, 0, 100000, 30000, '2026-12-03 12:00+09', '2026-12-06 23:59:59+09'
        from generate_series(71,72) n;
        """)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        statements = "delete from member where id in (71,72)", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
abstract class ReservationCardTestSupport {
    static final String NO = "IE-261201-TEST71";
    static final String BASE = "/api/reservations/" + NO + "/card-payments";
    static final String TOKEN = "X-Reservation-Token";
    @Autowired ReservationAccessStore tokens;
    @Autowired ReservationCardPaymentService cards;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired MovableClockConfig.MovableClock clock;
    @MockitoBean CardPaymentGateway gateway;
    String token;
    String order;

    /** 비회원 조회 토큰으로 결제창을 열 수 있는 실제 준비 주문을 만든다. */
    void prepareGuest() {
        token = tokens.issue(71).token();
        order = cards.prepare(NO, token, null).orderId();
    }

    @BeforeEach
    void resetClock() {
        clock.reset();
        when(gateway.isAvailable()).thenReturn(true);
    }

    /** 시험이 잡은 잠금에 실제 요청이 줄을 선 뒤에만 인증을 바꾼다. */
    void awaitBlockedBy(Connection blocker) throws SQLException {
        int pid;
        try (var query = blocker.createStatement(); var result = query.executeQuery("select pg_backend_pid()")) {
            result.next();
            pid = result.getInt(1);
        }
        Awaitility.await().atMost(5, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                select exists(select from pg_stat_activity
                where datname=current_database() and wait_event_type='Lock' and ?=any(pg_blocking_pids(pid)))
                """, Boolean.class, pid));
    }

    /** DB에 커밋된 입금·이력과 업체 호출 횟수를 함께 본다. */
    void counts(int calls, int paid) {
        verify(gateway, times(calls)).confirm(any(), any(), anyLong(), any());
        verify(gateway, never()).lookup(any());
        assertThat(db.queryForObject("select count(*) from payment", Integer.class)).isEqualTo(paid);
        assertThat(db.queryForObject("select count(*) from reservation_status_history", Integer.class)).isEqualTo(paid);
    }

    /** 회원 로그인 당시의 세션 판 번호를 저장한다. */
    MockHttpSession member(long id) {
        var session = new MockHttpSession();
        var auth = UsernamePasswordAuthenticationToken.authenticated(new LoginMember(id, clock.instant(), 0),
                null, List.of(new SimpleGrantedAuthority("ROLE_MEMBER")));
        session.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(auth));
        return session;
    }
}
