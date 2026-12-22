package com.ieumtour.reservation.service;

import static com.ieumtour.support.FixedClockConfig.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.FailureType;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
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
    @Autowired ReservationCardPaymentCheckJob job;
    @Autowired ReservationCardPaymentApprovalService approval;
    @Autowired MovableClock clock;
    @Autowired JdbcTemplate db;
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
    @DisplayName("승인 시작 24시간부터는 자동으로 조회하지 않는다")
    void afterDay() {
        clock.advance(Duration.ofDays(1));
        job.run();
        verify(gateway, never()).lookup(any());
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
}
