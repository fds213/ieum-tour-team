package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.APPROVED;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.CHECK_REQUIRED;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.FAILED;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static com.ieumtour.support.FixedClockConfig.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest;
import com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest.Action;
import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.FailureType;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/reservation/apply-fixtures.sql"}, statements = """
        insert into reservation (id, reservation_no, product_id, departure_id, channel, payment_plan, payment_method,
            booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant, total_amount, deposit_amount,
            deposit_due_at, balance_due_at)
        values (71, 'IE-261201-TESTAA', 401, 4001, 'WEB', 'FULL', 'CARD', '시험', '01000000000',
                'test@example.test', 1, 0, 0, 100000, 30000, '2026-12-03 12:00+09', null),
               (72, 'IE-261201-TESTBB', 401, 4001, 'WEB', 'FULL', 'CARD', '시험', '01000000000',
                'test@example.test', 1, 0, 0, 100000, 30000, '2026-12-03 12:00+09', null);
        insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                expires_at, status, payment_key, request_id, confirm_started_at)
        values (81, 71, 'first', 'FULL', 100000, now(), now(), 'CONFIRMING', 'test-marker', gen_random_uuid(), '2026-12-01 12:00+09');
        """)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ReservationCardPaymentCheckTest {
    private static final String KEY = "test-marker";
    private static final Failure TIMEOUT = new Failure(FailureType.CHECK_REQUIRED, null);
    private static final Failure MISSING = new Failure(FailureType.CHECK_REQUIRED, "NOT_FOUND_PAYMENT");
    @Autowired ReservationCardPaymentCheckService checks;
    @Autowired ReservationCardPaymentCheckJob job;
    @Autowired ReservationCardPaymentApprovalService approval;
    @Autowired MovableClock clock;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @MockitoBean CardPaymentGateway gateway;

    /** 승인 시작 시각으로 시계를 돌린다. */
    @BeforeEach
    void start() {
        clock.reset();
        when(gateway.isAvailable()).thenReturn(true);
    }

    /** 주문번호만 바꾸어 다른 거래인 경우도 만든다. */
    private Payment done(String order) {
        return new Payment(order, KEY, "KRW", 100000, 100000, "카드", false, "DONE", NOW, true, List.of());
    }

    @WithLoginAdmin
    @ParameterizedTest
    @ValueSource(strings = {"OTHER_PAYMENT", "SAVE_FAILED", "RESULT_MISMATCH"})
    @DisplayName("앞선 사유는 응답 누락과 늦은 거절에도 남고, 이번 조회가 거래 없음일 때만 종결한다")
    void latestLookup(String code) throws Exception {
        db.update("update card_payment_attempt set status='CHECK_REQUIRED', result_code=? where id=81", code);
        clock.advance(Duration.ofHours(1));
        when(gateway.lookup(KEY)).thenReturn(TIMEOUT, TIMEOUT, MISSING);
        job.run();
        verify(gateway).lookup(KEY);
        var late = approval.apply(81, new Failure(FailureType.FAILED, "INVALID_REQUEST"));
        assertThat(late.status()).isEqualTo(CHECK_REQUIRED);
        reconcile("CLOSE_NOT_FOUND", "CHECK_REQUIRED");
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class)).isEqualTo(code);
        reconcile("CLOSE_NOT_FOUND", "FAILED");
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class))
                .isEqualTo("STORE_CHECKED_NOT_FOUND_PAYMENT");
        recorded();
    }

    @WithLoginAdmin
    @ParameterizedTest
    @CsvSource({"CHECK,2", "CLOSE_NOT_FOUND,60"})
    @DisplayName("상점에서 전액 취소한 거래는 다시 조회하면 실패로 끝나고 거래 없음으로 끝냈다는 표시는 남지 않는다")
    void cancelled(String action, int minutes) throws Exception {
        clock.advance(Duration.ofMinutes(minutes));
        when(gateway.lookup(KEY)).thenReturn(new Payment("first", KEY, "KRW", 100000, 0, "카드", false,
                "CANCELED", NOW, true, List.of()));
        reconcile(action, "FAILED");
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class)).isEqualTo("CANCELED");
        recorded();
    }

    /** 첫 주문에 대한 관리자 요청을 만든다. 시험 상점을 확인했다는 값은 거래 없음으로 끝낼 때만 보낸다. */
    private MockHttpServletRequestBuilder request(long id, String action, String reason) {
        return post("/api/admin/reservations/{id}/card-payments/first/reconcile", id)
                .contentType("application/json").content("""
                        {"action":"%s","reason":"%s"%s}
                        """.formatted(action, reason, action.equals("CLOSE_NOT_FOUND") ? ",\"storeChecked\":true" : ""));
    }

    /** 관리자 조회가 끝났을 때의 주문 상태를 읽는다. */
    private void reconcile(String action, String state) throws Exception {
        mvc.perform(withCsrf(mvc, request(71, action, "  확인  "))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(state))
                .andExpect(jsonPath("$.data.paymentKey").doesNotExist());
    }

    /** 조회가 끝난 시각과 조회자, 앞뒤 공백을 지운 사유가 모두 있어야 한다. */
    private void recorded() {
        assertThat(db.queryForObject("""
                select reconciled_at from card_payment_attempt
                where id=81 and reconciled_by=9001 and reconcile_reason='확인'
                """, java.sql.Timestamp.class).toInstant()).isEqualTo(clock.instant());
    }

    /** 승인 완료와 두 기록이 함께 커밋됐는지 확인한다. */
    private void deposited() {
        assertThat(db.queryForObject("select status from card_payment_attempt where id=81", String.class))
                .isEqualTo("APPROVED");
        assertThat(db.queryForObject("select count(*) from payment", Integer.class)).isOne();
        assertThat(db.queryForObject("select count(*) from reservation_status_history", Integer.class)).isOne();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("승인 응답 유실과 서버 중단 모두 자동 조회는 2분부터 한 번만 입금한다")
    void recover(boolean lost) {
        if (lost) {
            approval.apply(81, TIMEOUT);
        }
        when(gateway.lookup(KEY)).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return done("first");
        });
        clock.advance(Duration.ofSeconds(119));
        job.run();
        verify(gateway, never()).lookup(any());
        clock.advance(Duration.ofSeconds(1));
        job.run();
        job.run();
        verify(gateway).lookup(KEY);
        deposited();
        assertThat(db.queryForObject("select reconciled_at is null from card_payment_attempt", Boolean.class)).isTrue();
    }

    @Test
    @DisplayName("업체 설정이 없으면 확인할 주문이 있어도 조회하지 않는다")
    void disabled() {
        clock.advance(Duration.ofMinutes(2));
        when(gateway.isAvailable()).thenReturn(false);
        job.run();
        verify(gateway, never()).lookup(any());
        assertThat(db.queryForObject("select status from card_payment_attempt", String.class)).isEqualTo("CONFIRMING");
    }

    @Test
    @DisplayName("하루가 지나면 자동 조회는 멈추고 담당자가 확인할 수 있다")
    void afterDay() {
        clock.advance(Duration.ofDays(1));
        job.run();
        verify(gateway, never()).lookup(any());
        when(gateway.lookup(KEY)).thenReturn(done("first"));
        var request = new AdminCardPaymentReconcileRequest(Action.CLOSE_NOT_FOUND, "확인");
        var result = checks.reconcile(71, "first", request, 9001);
        assertThat(result.status()).isEqualTo(APPROVED);
        recorded();
        deposited();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("담당자와 자동 조회가 겹치면 두 승인 또는 늦은 시간 초과 모두 입금은 한 번이며 조회 기록이 남는다")
    void overlap(boolean timeout) throws Exception {
        clock.advance(Duration.ofMinutes(2));
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(gateway.lookup(KEY)).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            started.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return timeout ? TIMEOUT : done("first");
        }).thenAnswer(call -> {
            if (!timeout) {
                release.countDown();
            }
            return done("first");
        });
        var request = new AdminCardPaymentReconcileRequest(Action.CHECK, "확인");
        try (var pool = Executors.newSingleThreadExecutor()) {
            var admin = pool.submit(() -> checks.reconcile(71, "first", request, 9001));
            assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
            job.run();
            release.countDown();
            assertThat(admin.get(10, TimeUnit.SECONDS).status()).isEqualTo(APPROVED);
        }
        verify(gateway, times(2)).lookup(KEY);
        recorded();
        deposited();
    }

    @WithLoginAdmin
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("거래 없음과 다른 주문은 한 시간 지난 뒤 담당자가 종결을 요청할 때만 닫는다")
    void close(boolean missing) throws Exception {
        String code = missing ? "NOT_FOUND_PAYMENT" : "OTHER_PAYMENT";
        when(gateway.lookup(KEY)).thenReturn(missing ? MISSING : done("other"));
        clock.advance(Duration.ofSeconds(3599));
        job.run();
        reconcile("CLOSE_NOT_FOUND", "CHECK_REQUIRED");
        recorded();
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class)).isEqualTo(code);
        clock.advance(Duration.ofSeconds(1));
        job.run();
        reconcile("CHECK", "CHECK_REQUIRED");
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class)).isEqualTo(code);
        reconcile("CLOSE_NOT_FOUND", "FAILED");
        verify(gateway, times(5)).lookup(KEY);
        recorded();
        mvc.perform(get("/api/admin/reservations/71")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cardPayments[0].status").value("FAILED"))
                .andExpect(jsonPath("$.data.cardPayments[0].resultCode").value("STORE_CHECKED_" + code))
                .andExpect(jsonPath("$.data.cardPayments[0].reconciledByName").value("시험 관리자"))
                .andExpect(jsonPath("$.data.cardPayments[0].reconciledAt").value("2026-12-01T13:00:00+09:00"))
                .andExpect(jsonPath("$.data.cardPayments[0].reconcileReason").value("확인"));
    }

    @WithLoginAdmin
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"storeChecked\":false", ",\"storeChecked\":\"true\"", ",\"storeChecked\":1",
            ",\"storeChecked\":null"})
    @DisplayName("시험 상점을 확인했다는 값이 참이 아니면 400이고 업체를 부르지 않으며 주문과 기록이 그대로다")
    void unchecked(String checked) throws Exception {
        approval.apply(81, MISSING);
        clock.advance(Duration.ofHours(1));
        var before = db.queryForMap("select * from card_payment_attempt where id=81");
        mvc.perform(withCsrf(mvc, request(71, "CLOSE_NOT_FOUND", "확인").content("""
                {"action":"CLOSE_NOT_FOUND","reason":"확인"%s}
                """.formatted(checked)))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        verifyNoInteractions(gateway);
        assertThat(db.queryForMap("select * from card_payment_attempt where id=81")).isEqualTo(before)
                .containsEntry("status", "CHECK_REQUIRED").containsEntry("reconciled_at", null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("거래 없음으로 끝낸 담당자의 기록은 앞선 조회를 대신하고 먼저 출발한 다른 담당자의 늦은 조회로 바뀌지 않는다")
    void closedByAnother(boolean approved) {
        clock.advance(Duration.ofHours(1));
        var check = new AdminCardPaymentReconcileRequest(Action.CHECK, "다른 담당자의 조회");
        var reason = "가".repeat(500);
        when(gateway.lookup(KEY)).thenReturn(MISSING).thenAnswer(call -> {
            checks.reconcile(71, "first", new AdminCardPaymentReconcileRequest(Action.CLOSE_NOT_FOUND, reason), 9001);
            clock.advance(Duration.ofSeconds(1));
            return approved ? done("first") : MISSING;
        }).thenReturn(MISSING);
        checks.reconcile(71, "first", check, 9002);
        assertThat(db.queryForObject("select reconciled_by from card_payment_attempt", Long.class)).isEqualTo(9002);
        assertThat(checks.reconcile(71, "first", check, 9002).status()).isEqualTo(FAILED);
        verify(gateway, times(3)).lookup(KEY);
        assertThat(db.queryForMap("select * from card_payment_attempt where id=81")).containsEntry("status", "FAILED")
                .containsEntry("result_code", "STORE_CHECKED_NOT_FOUND_PAYMENT").containsEntry("reconciled_by", 9001L)
                .containsEntry("reconcile_reason", reason)
                .containsEntry("reconciled_at", java.sql.Timestamp.from(NOW.plus(Duration.ofHours(1))));
        assertThat(db.queryForObject("select count(*) from payment", Integer.class)).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("앞선 거래 없음만으로는 닫지 않고 취소가 시작된 뒤에도 닫지 않는다")
    void noClose() throws Exception {
        clock.advance(Duration.ofHours(1));
        when(gateway.lookup(KEY)).thenReturn(MISSING).thenThrow(new IllegalStateException())
                .thenReturn(new Failure(FailureType.CHECK_REQUIRED, "NOT_FOUND_PAYMENT_SESSION"))
                .thenAnswer(call -> {
                    db.update("""
                            update card_payment_attempt set unmatched_cancel_started_at=now(),
                                unmatched_cancel_requested_at=now() where id=81
                            """);
                    return MISSING;
                });
        reconcile("CHECK", "CHECK_REQUIRED");
        clock.advance(Duration.ofSeconds(1));
        reconcile("CLOSE_NOT_FOUND", "CHECK_REQUIRED");
        recorded();
        reconcile("CLOSE_NOT_FOUND", "CHECK_REQUIRED");
        reconcile("CLOSE_NOT_FOUND", "CHECK_REQUIRED");
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class))
                .isEqualTo("RESULT_MISMATCH");
    }

    @Test
    @WithLoginAdmin
    @DisplayName("업체가 시험 상점을 확인했다는 표시와 같은 코드를 보내도 담당자가 끝낸 것으로 남기지 않는다")
    void foreignMark() throws Exception {
        clock.advance(Duration.ofHours(1));
        when(gateway.lookup(KEY)).thenReturn(new Failure(FailureType.CHECK_REQUIRED, "STORE_CHECKED_NOT_FOUND_PAYMENT"));
        reconcile("CLOSE_NOT_FOUND", "CHECK_REQUIRED");
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class)).isEqualTo("NO_RESPONSE");
        recorded();
    }

    @Test
    @DisplayName("첫 주문 조회가 예외여도 다음 번호의 주문을 처리한다")
    void next() {
        db.update("""
                insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                        expires_at, status, payment_key, request_id, confirm_started_at)
                select 82, 72, 'second', payment_type, amount, due_at, expires_at, status, 'second', gen_random_uuid(),
                       confirm_started_at from card_payment_attempt where id=81
                """);
        when(gateway.lookup(KEY)).thenThrow(new IllegalStateException());
        when(gateway.lookup("second")).thenReturn(MISSING);
        clock.advance(Duration.ofMinutes(2));
        job.run();
        var calls = inOrder(gateway);
        calls.verify(gateway).lookup(KEY);
        calls.verify(gateway).lookup("second");
        assertThat(db.queryForList("select result_code from card_payment_attempt order by id", String.class))
                .containsExactly("NO_RESPONSE", "NOT_FOUND_PAYMENT");
    }

    @Test
    @WithLoginAdmin
    @DisplayName("준비·만료·끝난 주문과 2분 전 승인 중에는 키가 없어도 조회와 기록 없이 현재 상태를 돌려준다")
    void skip() throws Exception {
        when(gateway.isAvailable()).thenReturn(false);
        clock.advance(Duration.ofSeconds(119));
        reconcile("CHECK", "CONFIRMING");
        db.update("update card_payment_attempt set status='FAILED'");
        reconcile("CLOSE_NOT_FOUND", "FAILED");
        db.update("update card_payment_attempt set status='READY', payment_key=null, request_id=null, confirm_started_at=null");
        reconcile("CHECK", "READY");
        reconcile("CLOSE_NOT_FOUND", "READY");
        db.update("update card_payment_attempt set status='EXPIRED'");
        reconcile("CHECK", "EXPIRED");
        verifyNoInteractions(gateway);
        assertThat(db.queryForObject("select reconciled_at is null from card_payment_attempt", Boolean.class)).isTrue();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("예약과 주문부터 확인하고 조회할 때만 업체 설정을 검사한다. 확인 필요는 즉시 조회할 수 있다")
    void unavailable() throws Exception {
        when(gateway.isAvailable()).thenReturn(false);
        approval.apply(81, TIMEOUT);
        mvc.perform(withCsrf(mvc, request(73, "CHECK", "확인"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_NOT_FOUND"));
        mvc.perform(withCsrf(mvc, request(72, "CHECK", "확인"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_NOT_FOUND"));
        mvc.perform(withCsrf(mvc, request(71, "CHECK", "확인"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_UNAVAILABLE"));
        clock.advance(Duration.ofMinutes(3));
        job.run();
        verify(gateway, never()).lookup(any());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("관리자도 CSRF가 필요하고 사유는 공백을 지운 뒤 1–500자여야 한다")
    void invalid() throws Exception {
        mvc.perform(request(71, "CHECK", "확인")).andExpect(status().isForbidden());
        for (String reason : List.of("   ", "\u00a0", "가".repeat(501))) {
            mvc.perform(withCsrf(mvc, request(71, "CHECK", reason))).andExpect(status().isBadRequest());
        }
        mvc.perform(withCsrf(mvc, request(71, "APPROVE", "확인"))).andExpect(status().isBadRequest());
        mvc.perform(withCsrf(mvc, request(0, "CHECK", "확인"))).andExpect(status().isBadRequest());
        mvc.perform(withCsrf(mvc, request(71, "1", "확인"))).andExpect(status().isBadRequest());
        mvc.perform(withCsrf(mvc, request(71, "CHECK", "확인").content("""
                {"action":1,"reason":"확인"}
                """))).andExpect(status().isBadRequest());
        mvc.perform(withCsrf(mvc, request(71, "CHECK", "확인").content("""
                {"action":"CHECK","reason":123}
                """))).andExpect(status().isBadRequest());
        verifyNoInteractions(gateway);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("확인 필요 주문은 즉시 조회하고 앞뒤 공백을 지운 500자 사유를 기록한다")
    void immediate() throws Exception {
        approval.apply(81, TIMEOUT);
        when(gateway.lookup(KEY)).thenReturn(TIMEOUT);
        var reason = "가".repeat(500);
        mvc.perform(withCsrf(mvc, request(71, "CHECK", " " + reason + " "))).andExpect(status().isOk());
        verify(gateway).lookup(KEY);
        assertThat(db.queryForObject("select reconcile_reason from card_payment_attempt", String.class)).isEqualTo(reason);
    }

    @Test
    @DisplayName("비회원과 회원은 관리자 조회를 할 수 없다")
    void denied() throws Exception {
        mvc.perform(withCsrf(mvc, request(71, "CHECK", "확인"))).andExpect(status().isUnauthorized());
        mvc.perform(withCsrf(mvc, request(71, "CHECK", "확인")).with(user("member").roles("MEMBER")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(gateway);
    }
}
