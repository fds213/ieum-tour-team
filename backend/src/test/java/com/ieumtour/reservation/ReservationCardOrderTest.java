package com.ieumtour.reservation;

import static com.ieumtour.reservation.MemberReservationApiTest.member;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static com.ieumtour.support.FixedClockConfig.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.service.ReservationAccessStore;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"CARD_PAYMENT_ENABLED=false", "TOSS_TEST_CLIENT_KEY=test_ck_fake",
        "TOSS_TEST_SECRET_KEY=test_sk_fake"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql(scripts = "/reservation/apply-fixtures.sql", statements = """
        insert into member (id, name, phone) values (77101, '하나', '01000000000'), (77102, '둘', '01000000000');
        insert into reservation (id, reservation_no, product_id, departure_id, channel, payment_plan, payment_method,
            booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant, total_amount, deposit_amount,
            deposit_due_at, balance_due_at)
        values (77100, 'IE-261201-TESTAA', 401, 4001, 'WEB', 'DEPOSIT', 'CARD', '시험', '01000000000',
                'test@example.test', 1, 0, 0, 500000, 100000, '2026-12-03 12:00+09', '2026-12-06 23:59:59+09');
        """)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"},
        statements = "delete from member where id in (77101, 77102)", executionPhase = AFTER_TEST_METHOD)
class ReservationCardOrderTest {
    private static final String DETAIL = "/api/reservations/IE-261201-TESTAA";
    private static final String GUEST = DETAIL + "/card-payments";
    private static final String MINE = "/api/me/reservations/IE-261201-TESTAA/card-payments";
    private static final String TOKEN = "X-Reservation-Token";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper mapper;
    @Autowired ReservationAccessStore tokens;
    @Autowired MovableClock clock;
    private String token;

    /** 각 시험은 신청 직후의 비회원 토큰으로 시작한다. */
    @BeforeEach
    void start() {
        clock.reset();
        token = tokens.issue(77100).token();
    }

    /** 두 탭이 같은 예약에서 보내는 요청이다. */
    private ResultActions prepare() throws Exception {
        return mvc.perform(withCsrf(mvc, post(GUEST).header(TOKEN, token)));
    }

    /** 준비에 성공한 주문만 돌려받는다. */
    private JsonNode order() throws Exception {
        var result = prepare().andExpect(status().isOk()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsByteArray()).get("data");
    }

    @Test
    @DisplayName("신규 신청을 꺼도 같은 예약을 두 탭에서 함께 준비하면 주문 한 건만 생기고 입금은 없다")
    void simultaneous() throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); return order(); });
            var two = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); return order(); });
            var first = one.get(20, TimeUnit.SECONDS);
            assertThat(first).isEqualTo(two.get(20, TimeUnit.SECONDS));
            assertThat(first.get("amount").asLong()).isEqualTo(100000);
            assertThat(first.get("paymentType").asString()).isEqualTo("DEPOSIT");
            assertThat(first.get("expiresAt").asString()).isEqualTo("2026-12-01T12:10:00+09:00");
            assertThat(first.size()).isEqualTo(6);
        }
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("select count(*) from payment", Integer.class)).isZero();
    }

    @Test
    @DisplayName("준비 10분째 같은 초까지는 재사용하고 이후 만료, 금액·기한·종류 변경 때마다 이전 주문을 먼저 닫는다")
    void replace() throws Exception {
        var first = order();
        clock.advance(Duration.ofMinutes(10).plusMillis(999));
        assertThat(order()).isEqualTo(first);
        clock.advance(Duration.ofMillis(1));
        var second = order();
        assertThat(second.get("orderId")).isNotEqualTo(first.get("orderId"));
        jdbc.update("update reservation set deposit_amount = 120000 where id = 77100");
        var third = order();
        assertThat(third.get("amount").asLong()).isEqualTo(120000);
        jdbc.update("update reservation set deposit_due_at = deposit_due_at + interval '1 hour' where id = 77100");
        assertThat(order().get("orderId")).isNotEqualTo(third.get("orderId"));
        jdbc.update("""
                update reservation set payment_plan = 'FULL', balance_due_at = null, total_amount = 120000
                where id = 77100
                """);
        assertThat(order().get("paymentType").asString()).isEqualTo("FULL");
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt where status = 'EXPIRED'",
                Integer.class)).isEqualTo(4);
    }

    @Test
    @DisplayName("기한과 같은 초에는 준비되고 1초 뒤에는 거절과 함께 주문 만료가 저장된다")
    void deadline() throws Exception {
        clock.advance(Duration.ofDays(2).minusSeconds(100));
        token = tokens.issue(77100).token();
        var first = order();
        assertThat(first.get("expiresAt").asString()).isEqualTo("2026-12-03T12:00:00+09:00");
        clock.advance(Duration.ofSeconds(100).plusMillis(999));
        assertThat(order()).isEqualTo(first);
        clock.advance(Duration.ofMillis(1));
        prepare().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_PAYABLE"));
        assertThat(jdbc.queryForObject("select status from card_payment_attempt", String.class)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("잔금은 기한이 지나도 받으며 정정과 추가요금을 제외한 100원은 준비하고 99원은 막는다")
    void balance() throws Exception {
        clock.advance(Duration.ofDays(7));
        token = tokens.issue(77100).token();
        jdbc.update("update reservation set payment_status = 'DEPOSIT_PAID' where id = 77100");
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at, voided_at) values
                (77100, 'DEPOSIT', 'BANK_TRANSFER', 499900, now(), null),
                (77100, 'DEPOSIT', 'BANK_TRANSFER', 100, now(), now()),
                (77100, 'EXTRA', 'BANK_TRANSFER', 100, now(), null)
                """);
        var balance = order();
        assertThat(balance.get("paymentType").asString()).isEqualTo("BALANCE");
        assertThat(balance.get("amount").asLong()).isEqualTo(100);
        jdbc.update("update reservation set total_amount = 499999 where id = 77100");
        prepare().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_PAYABLE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMING", "CHECK_REQUIRED"})
    @DisplayName("승인 중이거나 확인이 필요한 주문은 재준비하지 않고 상세에도 확인 상태를 표시한다")
    void pending(String state) throws Exception {
        order();
        jdbc.update("""
                update card_payment_attempt set status = ?, payment_key = 'fake', request_id = gen_random_uuid(),
                    confirm_started_at = now() where reservation_id = 77100
                """, state);
        clock.advance(Duration.ofMinutes(11));
        prepare().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_IN_PROGRESS"));
        mvc.perform(get(DETAIL).header(TOKEN, token)).andExpect(jsonPath("$.data.cardPayment.state").value(state));
    }

    @Test
    @DisplayName("비회원은 CSRF와 해당 예약의 유효한 토큰이 모두 필요하다")
    void guest() throws Exception {
        mvc.perform(post(GUEST).header(TOKEN, token)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post(GUEST))).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post(GUEST).header(TOKEN, tokens.issue(77101).token())))
                .andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post(MINE).with(member(77101, NOW)))).andExpect(status().isForbidden());
        clock.advance(Duration.ofMinutes(30));
        prepare().andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("RESERVATION_ACCESS_DENIED"));
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }

    @Test
    @DisplayName("무통장 예약은 주문을 만들지 않고, 유아 동반도 입금 없이 출발일이 지나면 받지 않는다")
    void closed() throws Exception {
        jdbc.update("update reservation set payment_method = 'BANK_TRANSFER' where id = 77100");
        prepare().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_PAYABLE"));
        jdbc.update("update reservation set payment_method = 'CARD', pax_infant = 1 where id = 77100");
        clock.advance(Duration.ofDays(20));
        token = tokens.issue(77100).token();
        prepare().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_PAYABLE"));
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }

    @Test
    @DisplayName("회원의 신청 직후 토큰은 상세만 허용하고 회원 본인의 로그인과 CSRF로만 주문을 준비한다")
    void owner() throws Exception {
        jdbc.update("update reservation set member_id = 77101 where id = 77100");
        mvc.perform(get(DETAIL).header(TOKEN, token)).andExpect(jsonPath("$.data.cardPayment.payBy").value("MEMBER_SESSION"));
        prepare().andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("RESERVATION_ACCESS_DENIED"));
        mvc.perform(withCsrf(mvc, post(MINE).header(TOKEN, token))).andExpect(status().isUnauthorized());
        mvc.perform(withCsrf(mvc, post(MINE).with(member(77102, NOW)))).andExpect(status().isForbidden());
        mvc.perform(post(MINE).with(member(77101, NOW))).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
        mvc.perform(withCsrf(mvc, post(MINE).with(member(77101, NOW)))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("비밀번호 재설정 전의 세션으로 주문을 준비하면 401과 함께 세션이 끝나고 주문은 생기지 않는다")
    void resetBeforeRequest() throws Exception {
        jdbc.update("update reservation set member_id = 77101 where id = 77100");
        var session = new MockHttpSession();
        var request = withCsrf(mvc, post(MINE).session(session).with(member(77101, NOW)));
        jdbc.update("update member set session_version = session_version + 1 where id = 77101");
        mvc.perform(request).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        assertThat(session.isInvalid()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"TOKEN", "EXPIRED", "RESET", "DISABLED", "RESET_READY"})
    @DisplayName("예약 잠금 대기 중 만료·재설정·사용 중지되면 회원 세션을 끝내고 주문을 만들거나 바꾸지 않는다")
    void expiredDuringLock(String reason) throws Exception {
        boolean owner = !"TOKEN".equals(reason);
        var session = new MockHttpSession();
        if (owner) {
            jdbc.update("update reservation set member_id = 77101 where id = 77100");
        }
        if ("RESET_READY".equals(reason)) {
            mvc.perform(withCsrf(mvc, post(MINE).with(member(77101, NOW)))).andExpect(status().isOk());
            jdbc.update("update reservation set deposit_amount = 120000 where id = 77100");
        }
        try (var pool = Executors.newSingleThreadExecutor(); var blocker = jdbc.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            blocker.createStatement().execute("select id from reservation where id = 77100 for update");
            var result = pool.submit(() -> owner
                    ? mvc.perform(withCsrf(mvc, post(MINE).session(session).with(member(77101, NOW))))
                    : prepare());
            long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
                    + " and wait_event_type = 'Lock'", Integer.class) == 0) {
                if (System.nanoTime() > timeout) {
                    throw new AssertionError("예약 잠금을 기다리지 않았습니다.");
                }
                Thread.sleep(20);
            }
            switch (reason) {
                case "RESET", "RESET_READY" -> jdbc.update("update member set session_version = session_version + 1 where id = 77101");
                case "DISABLED" -> jdbc.update("update member set status = 'DISABLED' where id = 77101");
                default -> clock.advance(Duration.ofHours(12));
            }
            blocker.rollback();
            var response = result.get(10, TimeUnit.SECONDS);
            if (owner) {
                response.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
                assertThat(session.isInvalid()).isTrue();
            } else {
                response.andExpect(status().isForbidden());
            }
        }
        boolean ready = "RESET_READY".equals(reason);
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isEqualTo(ready ? 1 : 0);
        if (ready) {
            assertThat(jdbc.queryForObject("select amount from card_payment_attempt where status = 'READY'", Long.class))
                    .isEqualTo(100000);
        }
    }
}
