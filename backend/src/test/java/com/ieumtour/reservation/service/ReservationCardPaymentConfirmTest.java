package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.support.AdminLogin;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.postgresql.PostgreSQLContainer;

class ReservationCardPaymentConfirmTest extends ReservationCardTestSupport {
    @Autowired PostgreSQLContainer postgres;
    @Autowired CardPaymentAttemptRepository attempts;
    @MockitoSpyBean ReservationRepository reservations;
    private String guest;
    private String mine;
    private Executable during = () -> {};

    /** 업체가 불릴 때는 다른 연결에서 승인 시작을 읽고 예약을 즉시 잠글 수 있다. */
    @BeforeEach
    void prepare() {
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
        preparePaths();
    }

    /** 시계를 옮긴 뒤에도 유효한 토큰과 실제 준비 주문을 쓴다. */
    private void preparePaths() {
        prepareGuest();
        guest = BASE + "/" + order;
        mine = guest.replace("/api/", "/api/me/");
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
        preparePaths();
        when(gateway.isAvailable()).thenReturn(false);
        send("reject", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_CONFLICT"));
        send("new", "30000").andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_UNAVAILABLE"));
        assertThat(attempts.findOpen(71).getStatus().name()).isEqualTo("READY");
        counts(1, 0);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("같은 해시로 경합하면 키가 다른 두 주문은 모두 승인하고 같은 키만 로그 노출 없이 409로 거절한다")
    void sameKey(boolean same, CapturedOutput output) throws Exception {
        var otherToken = tokens.issue(72).token();
        String id = cards.prepare("IE-261201-TEST72", otherToken, null).orderId();
        String marker = UUID.randomUUID().toString();
        String key = marker + "Aa";
        String otherKey = same ? key : marker + "BB";
        assertThat(otherKey.hashCode()).isEqualTo(key.hashCode());
        var other = confirm(BASE.replace("71", "72") + "/" + id, otherKey, "30000").header(TOKEN, otherToken);
        try (var pool = Executors.newFixedThreadPool(2); var blocker = db.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            blocker.createStatement().execute("select pg_advisory_xact_lock(506," + key.hashCode() + ")");
            var first = pool.submit(() -> send(key, "30000"));
            var second = pool.submit(() -> mvc.perform(withCsrf(mvc, other)));
            Awaitility.await().atMost(5, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                    select count(*) = 2 from pg_locks where locktype='advisory' and classid=506 and not granted
                    """, Boolean.class));
            blocker.rollback();
            var one = first.get(10, TimeUnit.SECONDS);
            var two = second.get(10, TimeUnit.SECONDS);
            boolean won = one.andReturn().getResponse().getStatus() == 200;
            (won ? one : two).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
            var remaining = won ? two : one;
            if (same) {
                remaining.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_CONFLICT"));
                assertThat(attempts.findOpen(won ? 72 : 71).getStatus().name()).isEqualTo("READY");
            } else {
                remaining.andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
            }
        }
        counts(same ? 1 : 2, same ? 1 : 2);
        assertThat(postgres.getLogs().contains(marker)).as("DB 로그에 키 노출").isFalse();
        assertThat(output.getAll().contains(marker)).as("서버 로그에 키 노출").isFalse();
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
        preparePaths();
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
        preparePaths();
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
        preparePaths();
        send("first", "30000").andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"));
        preparePaths();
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

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("잠금 대기 중 재설정된 회원과 만료된 비회원 토큰은 거절하고 주문은 준비 상태다")
    void resetWaiting(boolean owner) throws Exception {
        db.update("update reservation set member_id=? where id=71", owner ? 71 : null);
        var session = member(71);
        try (var pool = Executors.newSingleThreadExecutor(); var blocker = db.getDataSource().getConnection()) {
            blocker.setAutoCommit(false);
            blocker.createStatement().execute(owner ? "select id from reservation where id=71 for update"
                    : "select pg_advisory_xact_lock(506," + "key".hashCode() + ")");
            var request = access(owner ? mine : guest).session(session).header(TOKEN, token);
            var response = pool.submit(() -> mvc.perform(request));
            awaitBlockedBy(blocker);
            if (owner) {
                db.update("update member set session_version=1 where id=71");
            } else {
                clock.advance(Duration.ofMinutes(31));
            }
            blocker.rollback();
            response.get(10, TimeUnit.SECONDS).andExpect(owner ? status().isUnauthorized() : status().isForbidden());
        }
        assertThat(session.isInvalid()).isEqualTo(owner);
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
    @DisplayName("주문을 읽은 뒤 예약을 읽기 전에 입금이 끝나도 두 상태를 같은 시점으로 보여 준다")
    void resultSnapshot() throws Exception {
        doAnswer(call -> {
            try (var pool = Executors.newSingleThreadExecutor()) {
                pool.submit(() -> send("between", "30000").andExpect(jsonPath("$.data.status").value("APPROVED")))
                        .get(10, TimeUnit.SECONDS);
            }
            return call.callRealMethod();
        }).doCallRealMethod().when(reservations).findDetail(71);
        for (var expected : List.of(List.of("READY", "UNPAID"), List.of("APPROVED", "DEPOSIT_PAID"))) {
            mvc.perform(get(guest).header(TOKEN, token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value(expected.get(0)))
                    .andExpect(jsonPath("$.data.paymentStatus").value(expected.get(1)));
        }
        counts(1, 1);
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
