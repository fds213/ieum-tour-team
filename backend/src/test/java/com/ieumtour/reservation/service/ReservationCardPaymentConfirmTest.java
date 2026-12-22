package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.support.AdminLogin;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest(properties = {"TOSS_TEST_CLIENT_KEY=test_ck_fake", "TOSS_TEST_SECRET_KEY=test_sk_fake"})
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
class ReservationCardPaymentConfirmTest {
    private static final String NO = "IE-261201-TEST71";
    private static final String BASE = "/api/reservations/" + NO + "/card-payments";
    private static final String TOKEN = "X-Reservation-Token";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired MovableClockConfig.MovableClock clock;
    @Autowired ReservationAccessStore tokens;
    @Autowired ReservationCardPaymentService cards;
    @MockitoBean CardPaymentGateway gateway;
    @MockitoSpyBean CardPaymentAttemptRepository attempts;
    private String token;
    private String order;
    private String guest;
    private String mine;
    private Executable during = () -> {};

    /** 업체가 불릴 때는 다른 연결에서 승인 시작을 읽고 예약을 즉시 잠글 수 있다. */
    @BeforeEach
    void prepare() {
        clock.reset();
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.confirm(any(), any(), anyLong(), any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            String key = call.getArgument(0);
            String id = call.getArgument(1);
            long amount = call.getArgument(2);
            assertThat(db.queryForObject("""
                    select r.id from reservation r join card_payment_attempt a on r.id=a.reservation_id
                    where order_id=? and payment_key=? and amount=? and a.request_id=? and a.status='CONFIRMING'
                    and confirm_started_at is not null for update nowait
                    """, Long.class, id, key, amount, call.getArgument(3))).isNotNull();
            during.execute();
            return switch (key) {
                case "missing", "reject" -> new CardPaymentGateway.Failure(CardPaymentGateway.FailureType.FAILED,
                        key.equals("missing") ? "INVALID_PAYMENT_KEY" : "REJECT_CARD_COMPANY");
                case "timeout" -> throw new IllegalStateException();
                default -> new CardPaymentGateway.Payment(id, key, "KRW", amount, amount, "카드", false,
                        "DONE", clock.instant(), true, List.of());
            };
        });
        prepareGuest();
    }

    /** 시계를 옮긴 뒤에도 유효한 토큰과 실제 준비 주문을 쓴다. */
    private void prepareGuest() {
        token = tokens.issue(71).token();
        order = cards.prepare(NO, token, null).orderId();
        guest = BASE + "/" + order;
        mine = guest.replace("/api/", "/api/me/");
    }

    /** 회원 로그인 당시의 세션 판 번호를 저장한다. */
    private MockHttpSession member(long id) {
        var session = new MockHttpSession();
        var auth = UsernamePasswordAuthenticationToken.authenticated(new LoginMember(id, clock.instant(), 0),
                null, List.of(new SimpleGrantedAuthority("ROLE_MEMBER")));
        session.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(auth));
        return session;
    }

    /** 결제창에서 받은 값으로 승인 요청을 만든다. */
    private MockHttpServletRequestBuilder confirm(String path, String key, String amount) {
        return post(path + "/confirm").contentType("application/json")
                .content("{\"paymentKey\":\"" + key + "\",\"amount\":" + amount + "}");
    }

    /** 비회원의 승인 요청을 보낸다. */
    private ResultActions send(String key, String amount) throws Exception {
        return mvc.perform(withCsrf(mvc, confirm(guest, key, amount).header(TOKEN, token)));
    }

    /** DB에 커밋된 입금·이력과 업체 호출 횟수를 함께 본다. */
    private void counts(int calls, int paid) {
        verify(gateway, times(calls)).confirm(any(), any(), anyLong(), any());
        verify(gateway, never()).lookup(any());
        assertThat(db.queryForObject("select count(*) from payment", Integer.class)).isEqualTo(paid);
        assertThat(db.queryForObject("select count(*) from reservation_status_history", Integer.class)).isEqualTo(paid);
    }

    @Test
    @DisplayName("두 탭이 겹치고 응답을 놓쳐 기한 뒤 다시 보내도 승인·입금·이력은 한 건이다")
    void duplicate() throws Exception {
        var gate = new CyclicBarrier(2);
        during = () -> {
            gate.await(10, TimeUnit.SECONDS);
            gate.await(10, TimeUnit.SECONDS);
        };
        try (var pool = Executors.newSingleThreadExecutor()) {
            var first = pool.submit(() -> send("same", "30000"));
            gate.await(10, TimeUnit.SECONDS);
            send("same", "30000").andExpect(status().isOk()).andExpect(jsonPath("$.data.orderId").value(order))
                    .andExpect(jsonPath("$.data.status").value("CONFIRMING"));
            mvc.perform(get(guest).header(TOKEN, token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("CONFIRMING"))
                    .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"));
            gate.await(10, TimeUnit.SECONDS);
            first.get(10, TimeUnit.SECONDS).andExpect(status().isOk()).andExpect(jsonPath("$.data.orderId").value(order));
        }
        clock.advance(Duration.ofSeconds(601));
        send("same", "30000").andExpect(status().isOk()).andExpect(jsonPath("$.data.orderId").value(order))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        mvc.perform(get(guest).header(TOKEN, token)).andExpect(status().isOk()).andExpect(content().json("""
                {"success":true,"error":null,"data":{"orderId":"%s","status":"APPROVED","amount":30000,
                 "paymentType":"DEPOSIT","approvedAt":"2026-12-01T12:00:00+09:00","paymentStatus":"DEPOSIT_PAID"}}
                """.formatted(order), JsonCompareMode.STRICT));
        counts(1, 1);
    }

    @Test
    @DisplayName("금액이나 같은 주문의 키가 다르거나 다른 주문에 쓴 키면 승인하지 않는다")
    void conflict() throws Exception {
        send("wrong", "30001").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_CONFLICT"));
        counts(0, 0);
        send("reject", "30000").andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("FAILED"));
        send("wrong", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_CONFLICT"));
        send("reject", "30001").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_CONFLICT"));
        prepareGuest();
        when(gateway.isAvailable()).thenReturn(false);
        send("reject", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_CONFLICT"));
        send("new", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_UNAVAILABLE"));
        assertThat(attempts.findOpen(71).getStatus().name()).isEqualTo("READY");
        counts(1, 0);
    }

    @Test
    @DisplayName("두 예약이 같은 키를 동시에 선점해도 한 주문만 승인하고 나머지는 409로 준비 상태를 지킨다")
    void sameKey() throws Exception {
        var otherToken = tokens.issue(72).token();
        String id = cards.prepare("IE-261201-TEST72", otherToken, null).orderId();
        var gate = new CyclicBarrier(2);
        doAnswer(call -> {
            var used = db.queryForObject("select exists(select from card_payment_attempt where payment_key='race')", Boolean.class);
            gate.await(5, TimeUnit.SECONDS);
            return used;
        }).when(attempts).existsByPaymentKey("race");
        try (var pool = Executors.newSingleThreadExecutor()) {
            var first = pool.submit(() -> send("race", "30000"));
            var other = confirm(BASE.replace("71", "72") + "/" + id, "race", "30000").header(TOKEN, otherToken);
            var second = mvc.perform(withCsrf(mvc, other));
            var one = first.get(10, TimeUnit.SECONDS);
            boolean won = one.andReturn().getResponse().getStatus() == 200;
            (won ? one : second).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
            (won ? second : one).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_CONFLICT"));
            assertThat(attempts.findOpen(won ? 72 : 71).getStatus().name()).isEqualTo("READY");
        }
        counts(1, 1);
    }

    @Test
    @DisplayName("잘못된 형식은 업체에 보내지 않고 지어낸 키는 거절, 통신 예외는 확인 필요로 남긴다")
    void invalid() throws Exception {
        for (String key : List.of("", " ", "a b", "x".repeat(201))) {
            send(key, "30000").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        for (String amount : List.of("99", "30000.1", "\"30000\"", "null")) {
            send("key", amount).andExpect(status().isBadRequest());
        }
        counts(0, 0);
        send("missing", "30000").andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("FAILED"));
        prepareGuest();
        send("timeout", "30000").andExpect(jsonPath("$.data.status").value("CHECK_REQUIRED"));
        mvc.perform(withCsrf(mvc, post(BASE).header(TOKEN, token))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_IN_PROGRESS"));
        counts(2, 0);
    }

    @ParameterizedTest
    @CsvSource({"0,600,true", "0,601,false", "172740,60,true", "172740,61,false"})
    @DisplayName("준비 10분과 첫 결제 기한은 같은 초까지 승인하고 1초 뒤에는 만료된다")
    void boundary(long before, long after, boolean payable) throws Exception {
        clock.advance(Duration.ofSeconds(before));
        prepareGuest();
        clock.advance(Duration.ofSeconds(after).plusMillis(999));
        if (payable) {
            send("limit", "30000").andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        } else {
            send("limit", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_EXPIRED"));
        }
        counts(payable ? 1 : 0, payable ? 1 : 0);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("입금 전 확정과 유아 동반은 기한 뒤에 예약금과 잔금을 모두 받는다")
    void late(boolean infant) throws Exception {
        db.update("update reservation set status=?, pax_infant=? where id=71",
                infant ? "REQUESTED" : "CONFIRMED", infant ? 1 : 0);
        clock.advance(Duration.ofDays(7));
        prepareGuest();
        send("first", "30000").andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"));
        prepareGuest();
        send("last", "70000").andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        counts(2, 2);
    }

    @Test
    @DisplayName("예약 금액이 달라지면 주문을 닫아 커밋하고 거절한다")
    void changed() throws Exception {
        db.update("update reservation set deposit_amount=31000 where id=71");
        send("key", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_PAYABLE"));
        send("key", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_EXPIRED"));
        counts(0, 0);
    }

    /** 승인 요청마다 조회 토큰은 하나만 보낸다. */
    private MockHttpServletRequestBuilder access(String path) throws Exception {
        return withCsrf(mvc, confirm(path, "key", "30000"));
    }

    @Test
    @DisplayName("승인하려면 예약 소유권과 주문 소속이 맞고 CSRF가 있어야 한다")
    void owner() throws Exception {
        String other = cards.prepare("IE-261201-TEST72", tokens.issue(72).token(), null).orderId();
        String wrong = BASE + "/" + other;
        mvc.perform(access(wrong).header(TOKEN, token))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_FOUND"));
        var account = access(mine);
        mvc.perform(confirm(guest, "key", "30000").header(TOKEN, token)).andExpect(status().isForbidden());
        mvc.perform(account.session(member(71))).andExpect(status().isForbidden());
        mvc.perform(access(guest).header(TOKEN, tokens.issue(72).token())).andExpect(status().isForbidden());
        clock.advance(Duration.ofMinutes(31));
        mvc.perform(access(guest).header(TOKEN, token)).andExpect(status().isForbidden());
        db.update("update reservation set member_id=71 where id=71");
        mvc.perform(access(guest).header(TOKEN, tokens.issue(71).token())).andExpect(status().isForbidden());
        mvc.perform(account.session(member(72))).andExpect(status().isForbidden());
        mvc.perform(account.session(new MockHttpSession())).andExpect(status().isUnauthorized());
        mvc.perform(account.session(AdminLogin.login(mvc, "test-super"))).andExpect(status().isForbidden());
        mvc.perform(confirm(mine, "key", "30000").session(member(71))).andExpect(status().isForbidden());
        db.update("update member set session_version=1 where id=71");
        mvc.perform(account.session(member(71))).andExpect(status().isUnauthorized());
        counts(0, 0);
    }

    @Test
    @DisplayName("예약 잠금 대기 중 재설정된 회원은 401로 세션이 끝나고 주문은 준비 상태다")
    void resetWaiting() throws Exception {
        db.update("update reservation set member_id=71 where id=71");
        var session = member(71);
        try (var pool = Executors.newSingleThreadExecutor(); var blocker = db.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            blocker.createStatement().execute("select id from reservation where id=71 for update");
            var request = withCsrf(mvc, confirm(mine, "key", "30000").session(session));
            var response = pool.submit(() -> mvc.perform(request));
            Awaitility.await().atMost(5, TimeUnit.SECONDS).until(() -> db.queryForObject(
                    "select exists(select from pg_stat_activity where wait_event_type='Lock' and query like '%reservation%')", Boolean.class));
            db.update("update member set session_version=1 where id=71");
            blocker.rollback();
            response.get(10, TimeUnit.SECONDS).andExpect(status().isUnauthorized());
        }
        assertThat(session.isInvalid()).isTrue();
        assertThat(attempts.findOpen(71).getStatus().name()).isEqualTo("READY");
        counts(0, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"token", "logout", "reset"})
    @DisplayName("승인 시작 뒤 토큰 만료·로그아웃·재설정은 입금을 막지 않고 재전송만 거절한다")
    void ended(String reason) throws Exception {
        var session = member(71);
        boolean owner = !reason.equals("token");
        if (owner) {
            db.update("update reservation set member_id=71 where id=71");
        }
        during = switch (reason) {
            case "logout" -> session::invalidate;
            case "reset" -> () -> db.update("update member set session_version=1 where id=71");
            default -> () -> clock.advance(Duration.ofMinutes(31));
        };
        var request = withCsrf(mvc, confirm(owner ? mine : guest, "key", "30000").session(session).header(TOKEN, token));
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        mvc.perform(request).andExpect(owner ? status().isUnauthorized() : status().isForbidden());
        counts(1, 1);
    }

    @Test
    @DisplayName("조회도 주문이 같은 예약에 속하고 토큰이나 로그인 세션이 본인 것이어야 한다")
    void resultOwner() throws Exception {
        String other = cards.prepare("IE-261201-TEST72", tokens.issue(72).token(), null).orderId();
        clearInvocations(gateway);
        for (String wrong : List.of(other, "missing")) {
            mvc.perform(get(BASE + "/" + wrong).header(TOKEN, token))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_FOUND"));
        }
        mvc.perform(get(mine).session(member(71))).andExpect(status().isForbidden());
        mvc.perform(get(guest).header(TOKEN, tokens.issue(72).token())).andExpect(status().isForbidden());
        mvc.perform(get(guest)).andExpect(status().isForbidden());
        clock.advance(Duration.ofMinutes(31));
        mvc.perform(get(guest).header(TOKEN, token)).andExpect(status().isForbidden());
        db.update("update reservation set member_id=71 where id=71");
        mvc.perform(get(guest).header(TOKEN, tokens.issue(71).token())).andExpect(status().isForbidden());
        mvc.perform(get(mine).session(member(72))).andExpect(status().isForbidden());
        mvc.perform(get(mine)).andExpect(status().isUnauthorized());
        mvc.perform(get(mine).session(AdminLogin.login(mvc, "test-super"))).andExpect(status().isForbidden());
        mvc.perform(get(mine).session(member(71))).andExpect(status().isOk()).andExpect(content().json("""
                {"success":true,"error":null,"data":{"orderId":"%s","status":"READY","amount":30000,
                 "paymentType":"DEPOSIT","approvedAt":null,"paymentStatus":"UNPAID"}}
                """.formatted(order), JsonCompareMode.STRICT));
        db.update("update member set session_version=1 where id=71");
        mvc.perform(get(mine).session(member(71))).andExpect(status().isUnauthorized());
        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("승인 응답을 받지 못한 회원도 업체를 다시 부르지 않고 저장된 확인 필요 상태를 읽는다")
    void resultPending() throws Exception {
        db.update("update reservation set member_id=71 where id=71");
        var session = member(71);
        mvc.perform(withCsrf(mvc, confirm(mine, "timeout", "30000").session(session)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECK_REQUIRED"));
        counts(1, 0);
        clearInvocations(gateway);
        mvc.perform(get(mine).session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(order))
                .andExpect(jsonPath("$.data.status").value("CHECK_REQUIRED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"));
        verifyNoInteractions(gateway);
    }
}
