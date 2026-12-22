package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.*;
import static com.ieumtour.reservation.entity.PaymentStatus.*;
import static com.ieumtour.reservation.service.ReservationAlimtalkMessage.Type.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ieumtour.reservation.dto.CardPaymentResult;
import com.ieumtour.reservation.service.CardPaymentGateway.*;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;

@SpringBootTest
@Import(TestcontainersConfig.class)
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
        values (81, 71, 'first', 'FULL', 100000, now(), now(), 'CONFIRMING', 'test-marker', gen_random_uuid(), now());
        """)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ReservationCardPaymentApprovalTest {
    private static final Instant AT = Instant.parse("2026-12-01T01:05:00Z");
    private static final String KEY = "test-marker";
    @Autowired ReservationCardPaymentApprovalService service;
    @Autowired JdbcTemplate db;
    @MockitoBean CardPaymentGateway gateway;
    @MockitoBean ReservationAlimtalkSender sender;

    /** 주문과 일치하는 전액 또는 분할 결제 응답을 만든다. */
    private Payment done(String order, String key, long amount) {
        return new Payment(order, key, "KRW", amount, amount, "카드", false, "DONE", AT, true, List.of());
    }

    /** 실제 커밋된 입금과 이력 수를 확인한다. */
    private void counts(int expected) {
        assertThat(db.queryForObject("select count(*) from payment where reservation_id=71", Integer.class)).isEqualTo(expected);
        assertThat(db.queryForObject("select count(*) from reservation_status_history", Integer.class)).isEqualTo(expected);
        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("예약금과 잔금만 시스템 입금으로 기록하고 예약상태와 좌석은 그대로 둔다")
    void installments() {
        db.update("update reservation set payment_plan='DEPOSIT', balance_due_at=deposit_due_at + interval '3 days' where id=71");
        db.update("update card_payment_attempt set payment_type='DEPOSIT', amount=30000");
        assertThat(service.apply(81, done("first", KEY, 30000)).paymentStatus()).isEqualTo(DEPOSIT_PAID);
        db.update("""
                insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                        expires_at, status, payment_key, request_id, confirm_started_at)
                values (82, 71, 'last', 'BALANCE', 70000, now(), now(), 'CONFIRMING', 'second', gen_random_uuid(), now())
                """);
        var last = service.apply(82, done("last", "second", 70000));
        assertThat(last.paymentStatus()).isEqualTo(PAID);
        assertThat(last.approvedAt().toInstant()).isEqualTo(AT);
        counts(2);
        assertThat(db.queryForList("""
                select p.amount from payment p join card_payment_attempt a on a.id=p.card_payment_attempt_id
                where p.method='CARD' and p.pg_tid=a.payment_key and p.paid_at=a.approved_at and a.status='APPROVED'
                    and p.recorded_by is null and p.depositor_name is null and p.request_id is null order by p.id
                """, Long.class)).containsExactly(30000L, 70000L);
        assertThat(db.queryForList("""
                select from_value || '>' || to_value from reservation_status_history where field='PAYMENT_STATUS'
                and changed_by_type='SYSTEM' and changed_by_id is null order by id
                """, String.class)).containsExactly("UNPAID>DEPOSIT_PAID", "DEPOSIT_PAID>PAID");
        assertThat(db.queryForObject("select status from reservation where id=71", String.class)).isEqualTo("REQUESTED");
        assertThat(db.queryForObject("select reserved_pax from travel_departure where id=4001", Integer.class)).isEqualTo(5);
        var messages = ArgumentCaptor.forClass(ReservationAlimtalkMessage.class);
        verify(sender, times(3)).send(messages.capture());
        assertThat(messages.getAllValues()).extracting(ReservationAlimtalkMessage::type).containsExactly(PAYMENT, BALANCE, PAYMENT);
    }

    @Test
    @DisplayName("같은 승인 결과가 두 스레드에서 함께 오고 다시 와도 입금·이력·알림은 한 번이다")
    void duplicate() throws Exception {
        var start = new CyclicBarrier(2);
        var payment = done("first", KEY, 100000);
        Callable<CardPaymentResult> call = () -> {
            start.await(10, TimeUnit.SECONDS);
            return service.apply(81, payment);
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(call);
            var two = pool.submit(call);
            var saved = one.get(15, TimeUnit.SECONDS);
            assertThat(saved.status()).isEqualTo(APPROVED);
            assertThat(saved.paymentStatus()).isEqualTo(PAID);
            assertThat(two.get(15, TimeUnit.SECONDS)).isEqualTo(saved);
            assertThat(service.apply(81, payment)).isEqualTo(saved);
            assertThat(service.apply(81, new Failure(FailureType.FAILED, "FDS_ERROR"))).isEqualTo(saved);
        }
        counts(1);
        verify(sender).send(argThat(m -> m.type() == PAYMENT && m.amount() == 100000));
        verifyNoMoreInteractions(sender);
    }

    /** 실패나 확인 필요일 때 입금과 알림이 없고 이유 코드가 저장된 것을 확인한다. */
    private void unpaid(Result result, String status, String code) {
        var response = service.apply(81, result);
        assertThat(response.status().name()).isEqualTo(status);
        assertThat(response.paymentStatus()).isEqualTo(UNPAID);
        assertThat(db.queryForObject("select result_code from card_payment_attempt where id=81", String.class)).isEqualTo(code);
        counts(0);
        verifyNoInteractions(sender);
    }

    @ParameterizedTest
    @CsvSource({
        "other,test-marker,KRW,100000,100000,카드,false,DONE,OTHER_PAYMENT",
        "first,other,KRW,100000,100000,카드,false,DONE,OTHER_PAYMENT",
        "other,test-marker,KRW,100000,0,카드,false,CANCELED,OTHER_PAYMENT",
        "first,other,KRW,100000,0,카드,false,EXPIRED,OTHER_PAYMENT",
        "first,test-marker,KRW,100001,100000,카드,false,DONE,RESULT_MISMATCH",
        "first,test-marker,KRW,100000,70000,카드,false,DONE,RESULT_MISMATCH",
        "first,test-marker,USD,100000,100000,카드,false,DONE,RESULT_MISMATCH",
        "first,test-marker,KRW,100000,100000,이체,false,DONE,RESULT_MISMATCH",
        "first,test-marker,KRW,100000,100000,카드,true,DONE,RESULT_MISMATCH"})
    @DisplayName("다른 거래는 상태와 무관하게, 맞지 않는 승인은 차이가 하나뿐이어도 입금하지 않는다")
    void mismatch(String order, String key, String currency, long total, long balance, String method,
                  boolean easyPay, String status, String code) {
        unpaid(new Payment(order, key, currency, total, balance, method, easyPay, status, AT, true, List.of()),
                "CHECK_REQUIRED", code);
    }

    @ParameterizedTest
    @CsvSource({"ABORTED,0,FAILED,ABORTED", "EXPIRED,0,FAILED,EXPIRED", "CANCELED,0,FAILED,CANCELED",
            "PARTIAL_CANCELED,0,FAILED,CANCELED",
            "CANCELED,1,CHECK_REQUIRED,CANCELED", "PARTIAL_CANCELED,10,CHECK_REQUIRED,RESULT_MISMATCH",
            "WAITING_FOR_DEPOSIT,0,CHECK_REQUIRED,RESULT_MISMATCH", "READY,0,CHECK_REQUIRED,READY",
            "IN_PROGRESS,0,CHECK_REQUIRED,IN_PROGRESS", "NEW,0,CHECK_REQUIRED,NEW"})
    @DisplayName("업체가 알려 준 상태와 남은 금액으로 실패와 확인 필요를 구분한다")
    void states(String status, long balance, String expected, String code) {
        unpaid(new Payment("first", KEY, "KRW", 100000, balance, null, false, status, null, true, List.of()), expected, code);
    }

    @Test
    @DisplayName("코드가 없거나 저장할 수 없으면 응답 없음으로, 명백한 거절은 실패로 남긴다")
    void errors() {
        unpaid(null, "CHECK_REQUIRED", "NO_RESPONSE");
        for (String code : new String[]{null, "x".repeat(101), "a b"}) {
            unpaid(new Failure(FailureType.CHECK_REQUIRED, code), "CHECK_REQUIRED", "NO_RESPONSE");
        }
        unpaid(new Failure(FailureType.CHECK_REQUIRED, "PROVIDER_ERROR"), "CHECK_REQUIRED", "PROVIDER_ERROR");
        unpaid(new Failure(FailureType.FAILED, "FDS_ERROR"), "FAILED", "FDS_ERROR");
        unpaid(done("first", KEY, 100000), "FAILED", "FDS_ERROR");
    }

    @ParameterizedTest
    @CsvSource({"other,100000,OTHER_PAYMENT", "first,99999,RESULT_MISMATCH", "first,100000,SAVE_FAILED"})
    @DisplayName("조회 실패와 중간 응답 뒤 늦은 거절로 주문을 닫지 않고 정상 승인은 입금한다")
    void retry(String order, long amount, String code) {
        if (code.equals("RESULT_MISMATCH")) unpaid(done("other", KEY, amount), "CHECK_REQUIRED", "OTHER_PAYMENT");
        if (code.equals("SAVE_FAILED")) db.update("update reservation set total_amount=110000 where id=71");
        unpaid(done(order, KEY, amount), "CHECK_REQUIRED", code);
        var rejected = new Failure(FailureType.FAILED, "INVALID_REQUEST");
        unpaid(rejected, "CHECK_REQUIRED", code);
        unpaid(new Failure(FailureType.CHECK_REQUIRED, null), "CHECK_REQUIRED", code);
        unpaid(rejected, "CHECK_REQUIRED", code);
        states("IN_PROGRESS", 0, "CHECK_REQUIRED", code);
        unpaid(rejected, "CHECK_REQUIRED", code);
        db.update("update reservation set total_amount=100000 where id=71");
        assertThat(service.apply(81, done("first", KEY, 100000)).status()).isEqualTo(APPROVED);
        assertThat(db.queryForObject("select result_code from card_payment_attempt", String.class)).isNull();
        counts(1);
    }

    @Test
    @DisplayName("다른 예약에 쓴 결제 식별값이면 입금을 되돌리고 별도로 확인 필요를 남기며 식별값을 기록하지 않는다")
    @ExtendWith(OutputCaptureExtension.class)
    void rollback(CapturedOutput output) {
        db.update("""
                insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                    expires_at, status, payment_key, request_id, confirm_started_at, approved_at)
                values (82, 72, 'other', 'FULL', 100000, now(), now(), 'APPROVED', 'old', gen_random_uuid(), now(), now())
                """);
        db.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at, pg_tid, card_payment_attempt_id)
                values (72, 'FULL', 'CARD', 100000, now(), ?, 82)
                """, KEY);
        unpaid(done("first", KEY, 100000), "CHECK_REQUIRED", "SAVE_FAILED");
        assertThat(output.getAll()).contains("payment_pg_tid_idx").doesNotContain(KEY);
    }

    @ParameterizedTest
    @CsvSource({"CANCELED", "PARTIAL_CANCELED"})
    @DisplayName("취소 시작 뒤에는 맞는 승인으로도 입금하지 않고 같은 거래가 전액 취소된 뒤에만 닫는다")
    void cancelling(String status) {
        db.update("""
                update card_payment_attempt set status='CHECK_REQUIRED', reconciled_by=9001, reconciled_at=now(),
                    reconcile_reason='시험', unmatched_cancel_started_at=now(), unmatched_cancel_requested_at=now()
                """);
        unpaid(done("first", KEY, 100000), "CHECK_REQUIRED", "RESULT_MISMATCH");
        states("EXPIRED", 0, "CHECK_REQUIRED", "RESULT_MISMATCH");
        states(status, 0, "FAILED", "CANCELED");
    }
}
