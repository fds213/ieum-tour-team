package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest.Action.CANCEL_UNMATCHED;
import static com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest.Action.CHECK;
import static com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest.Action.CLOSE_NOT_FOUND;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.APPROVED;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.CHECK_REQUIRED;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.FAILED;
import static com.ieumtour.support.FixedClockConfig.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest;
import com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest.Action;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.CardPaymentAttempt.Status;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.service.CardPaymentGateway.Cancellation;
import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.FailureType;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.ieumtour.reservation.service.CardPaymentGateway.Result;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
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
                'test@example.test', 1, 0, 0, 100000, 30000, '2026-12-03 12:00+09', null);
        insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                expires_at, status, payment_key, request_id, confirm_started_at)
        values (81, 71, 'first', 'FULL', 100000, now(), now(), 'CONFIRMING', 'sample', gen_random_uuid(), '2026-12-01 12:00+09');
        """)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ReservationCardPaymentUnmatchedTest {
    private static final Failure LOST = new Failure(FailureType.CHECK_REQUIRED, null);
    private static final Failure REJECTED = new Failure(FailureType.FAILED, "NOT_CANCELABLE_AMOUNT");
    private static final Duration WAIT = Duration.ofMinutes(5);
    @Autowired ReservationCardPaymentCheckService checks;
    @Autowired CardPaymentAttemptRepository attempts;
    @Autowired MovableClock clock;
    @Autowired JdbcTemplate db;
    @MockitoBean CardPaymentGateway gateway;
    private final List<UUID> keys = new CopyOnWriteArrayList<>();
    private final List<Long> owners = new CopyOnWriteArrayList<>();
    private Supplier<Result> lookup = () -> payment("DONE", 90000, "sample");
    private Supplier<Result> cancel = () -> LOST;
    private UUID requestId;

    /** 두 업체 호출 모두 잠금 밖에서 하고, 취소 전에 사유·시각과 함께 처리권을 먼저 커밋해야 한다. */
    @BeforeEach
    void start() {
        clock.reset();
        clock.advance(Duration.ofHours(1).plusNanos(123456321));
        requestId = order().getRequestId();
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup("sample")).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return lookup.get();
        });
        when(gateway.cancelRemaining(any(), any(), any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(call.<String>getArgument(0)).isEqualTo("sample");
            assertThat(call.<UUID>getArgument(1)).isEqualTo(requestId);
            var stored = order();
            owners.add(stored.getReconciledBy());
            assertThat(stored.getReconcileReason()).isEqualTo("확인" + stored.getReconciledBy());
            assertThat(stored.getUnmatchedCancelStartedAt()).isEqualTo(clock.instant().truncatedTo(ChronoUnit.MICROS));
            UUID key = call.getArgument(2);
            assertThat(key).isEqualTo(CardCancellationKey.of(requestId, stored.getUnmatchedCancelRequestedAt()));
            keys.add(key);
            return cancel.get();
        });
    }

    /** 응답을 기다리는 사이에도 DB에서 최신 주문을 다시 읽는다. */
    private CardPaymentAttempt order() {
        return attempts.findById(81L);
    }

    /** 같은 주문에 대해 업체가 돌려줄 승인과 취소 내역을 만든다. */
    private Payment payment(String status, long balance, String key, Cancellation... history) {
        return new Payment("first", key, "KRW", "DONE".equals(status) ? balance : 90000, balance,
                "카드", false, status, NOW, true, List.of(history));
    }

    /** 첫 관리자와 이어받은 관리자의 사유를 구분한다. */
    private Status review(Action action, long admin) {
        return checks.reconcile(71, "first", new AdminCardPaymentReconcileRequest(action, "확인" + admin), admin).status();
    }

    /** 주문의 결말과 실제 입금 건수를 함께 확인한다. */
    private void assertStored(Status expected) {
        var stored = order();
        assertThat(stored.getStatus()).isEqualTo(expected);
        assertThat(db.queryForObject("select count(*) from payment", Integer.class)).isEqualTo(expected == APPROVED ? 1 : 0);
        if (expected == CHECK_REQUIRED) {
            assertThat(stored.getResultCode()).isEqualTo("RESULT_MISMATCH");
        } else if (expected == FAILED) {
            assertThat(stored.getResultCode()).isEqualTo("CANCELED");
        }
    }

    @Test
    @DisplayName("금액이 다른 승인만 한 번 취소하고 마이크로초 아래가 있는 시각에도 내 응답을 반영한다")
    void mismatch() {
        cancel = () -> payment("CANCELED", 0, "sample");
        assertThat(review(CANCEL_UNMATCHED, 9001)).isEqualTo(FAILED);
        assertThat(keys).hasSize(1);
        assertStored(FAILED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DONE", "IN_PROGRESS", "조회 실패", "다른 거래", "자동 조회 선입금"})
    @DisplayName("정상 승인·진행 중·조회 실패·다른 거래에는 취소 시각이 남지 않아 정상 승인을 한 번 입금한다")
    void deposit(String first) {
        lookup = () -> switch (first) {
            case "조회 실패" -> LOST;
            case "다른 거래" -> payment("DONE", 90000, "other");
            case "자동 조회 선입금" -> {
                lookup = () -> payment("DONE", 100000, "sample");
                checks.check(81);
                yield LOST;
            }
            default -> payment(first, 100000, "sample");
        };
        var expected = first.equals("DONE") || first.equals("자동 조회 선입금") ? APPROVED : CHECK_REQUIRED;
        assertThat(review(CANCEL_UNMATCHED, 9001)).isEqualTo(expected);
        assertThat(order().getReconciledBy()).isEqualTo(9001L);
        assertThat(order().getUnmatchedCancelStartedAt()).isNull();
        lookup = () -> payment("DONE", 100000, "sample");
        assertThat(review(CHECK, 9002)).isEqualTo(APPROVED);
        assertThat(keys).isEmpty();
        assertStored(APPROVED);
    }

    @Test
    @DisplayName("두 관리자 모두 조회해도 한 명만 취소하고 5분 전에는 호출도 기록도 없다")
    void together() throws Exception {
        var barrier = new CyclicBarrier(2);
        when(gateway.lookup("sample")).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            barrier.await(10, TimeUnit.SECONDS);
            return lookup.get();
        });
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> review(CANCEL_UNMATCHED, 9001));
            var second = pool.submit(() -> review(CANCEL_UNMATCHED, 9002));
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(CHECK_REQUIRED);
            assertThat(second.get(15, TimeUnit.SECONDS)).isEqualTo(CHECK_REQUIRED);
        }
        assertThat(keys).hasSize(1);
        var winner = order();
        assertThat(owners).containsExactly(winner.getReconciledBy());
        assertThat(winner.getReconcileReason()).isEqualTo("확인" + winner.getReconciledBy());
        clearInvocations(gateway);
        clock.advance(Duration.ofSeconds(299));
        assertThat(review(CANCEL_UNMATCHED, 9003)).isEqualTo(CHECK_REQUIRED);
        verifyNoInteractions(gateway);
        assertThat(order()).usingRecursiveComparison().isEqualTo(winner);
        assertStored(CHECK_REQUIRED);
    }

    @Test
    @DisplayName("전액 취소 응답이 끊기면 5분 뒤 조회에서 잔액 0원의 부분 취소를 찾아 요청 없이 닫는다")
    void lostResponse() {
        cancel = () -> { throw new IllegalStateException(); };
        review(CANCEL_UNMATCHED, 9001);
        clock.advance(WAIT);
        lookup = () -> payment("PARTIAL_CANCELED", 0, "sample",
                new Cancellation("test", requestId.toString(), 90000, "DONE", clock.instant()));
        assertThat(review(CANCEL_UNMATCHED, 9002)).isEqualTo(FAILED);
        assertThat(keys).hasSize(1);
        verify(gateway, times(2)).lookup("sample");
        assertStored(FAILED);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 3})
    @DisplayName("분명한 거절 뒤에만 두 시각을 함께 옮겨 키를 바꾸고, 그 응답을 잃으면 조회 후 같은 키로 남은 금액을 취소한다")
    void retry(long seconds) {
        lookup = () -> payment("PARTIAL_CANCELED", 70000, "sample",
                new Cancellation("test", "이전 취소", 20000, "DONE", NOW));
        cancel = () -> {
            clock.advance(Duration.ofSeconds(seconds));
            return REJECTED;
        };
        review(CANCEL_UNMATCHED, 9001);
        assertStored(CHECK_REQUIRED);
        var next = order().getUnmatchedCancelRequestedAt();
        assertThat(next).isEqualTo(order().getUnmatchedCancelStartedAt())
                .isEqualTo(clock.instant().truncatedTo(ChronoUnit.MICROS).plus(seconds == 0 ? 1 : 0, ChronoUnit.MICROS));
        review(CANCEL_UNMATCHED, 9002);
        assertThat(keys).hasSize(1);
        clock.advance(WAIT.plusSeconds(1));
        cancel = () -> LOST;
        review(CANCEL_UNMATCHED, 9001);
        assertStored(CHECK_REQUIRED);
        clock.advance(WAIT);
        cancel = () -> payment("PARTIAL_CANCELED", 0, "sample");
        assertThat(review(CANCEL_UNMATCHED, 9002)).isEqualTo(FAILED);
        assertThat(keys).hasSize(3);
        assertThat(keys.get(1)).isNotEqualTo(keys.get(0)).isEqualTo(keys.get(2));
        verify(gateway, times(3)).lookup("sample");
        assertStored(FAILED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"식별값 다름", "잔액 남음", "응답 없음"})
    @DisplayName("취소 결과가 불확실할 때 바로 다시 보내지 않고 이후 우리 취소나 미완료 취소, 잔액 변경이 보이면 멈춘다")
    void uncertain(String reason) {
        cancel = () -> switch (reason) {
            case "식별값 다름" -> payment("CANCELED", 0, "other");
            case "잔액 남음" -> payment("PARTIAL_CANCELED", 20000, "sample");
            default -> LOST;
        };
        review(CANCEL_UNMATCHED, 9001);
        assertStored(CHECK_REQUIRED);
        clock.advance(WAIT);
        for (var result : List.of(
                payment("PARTIAL_CANCELED", 90000, "sample", new Cancellation("test", requestId.toString(), 10000, "DONE", NOW)),
                payment("PARTIAL_CANCELED", 90000, "sample", new Cancellation("test", "처리 중", 10000, "IN_PROGRESS", NOW)),
                payment("PARTIAL_CANCELED", 80000, "sample", new Cancellation("test", "다른 취소", 10000, "DONE", NOW)))) {
            lookup = () -> result;
            review(CANCEL_UNMATCHED, 9002);
        }
        assertThat(keys).hasSize(1);
        assertStored(CHECK_REQUIRED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"부분취소 없음", "첫 조회에 포함", "첫 조회 뒤", "첫 조회 뒤 · 서버 시계가 2초 빠름"})
    @DisplayName("첫 취소의 응답을 잃으면 그때 저장한 잔액과 지금 잔액이 같을 때만 같은 키로 다시 보낸다")
    void storedBalance(String partial) {
        // 조회를 시작하고 1초 뒤에 취소됐다. 서버 시계가 2초 빠르면 업체에는 조회를 시작하기 1초 전으로 남는다.
        var canceledAt = clock.instant().truncatedTo(ChronoUnit.SECONDS).plusSeconds(partial.endsWith("빠름") ? -1 : 1);
        var before = payment("DONE", 90000, "sample");
        var after = payment("PARTIAL_CANCELED", 70000, "sample",
                new Cancellation("test", "다른 취소", 20000, "DONE", canceledAt));
        var first = partial.equals("첫 조회에 포함") ? after : before;
        var next = partial.equals("부분취소 없음") ? before : after;
        lookup = () -> {
            clock.advance(Duration.ofSeconds(3));
            return first;
        };
        review(CANCEL_UNMATCHED, 9001);
        assertThat(keys).hasSize(1);
        clock.advance(WAIT);
        lookup = () -> next;
        review(CANCEL_UNMATCHED, 9002);
        assertThat(keys).hasSize(first == next ? 2 : 1).containsOnly(keys.getFirst());
        assertThat(order().getUnmatchedCancelBalance()).isEqualTo(first.balanceAmount());
        assertStored(CHECK_REQUIRED);
    }

    @Test
    @DisplayName("분명히 거절되면 저장한 잔액을 비우고, 새 키를 처음 쓸 때 조회한 잔액이 그대로일 때만 그 키로 다시 보낸다")
    void balanceAfterRejection() {
        cancel = () -> REJECTED;
        review(CANCEL_UNMATCHED, 9001);
        assertThat(order().getUnmatchedCancelBalance()).isNull();
        clock.advance(WAIT.plusSeconds(1));
        cancel = () -> LOST;
        var used = new Cancellation("test", "다른 취소", 20000, "DONE", clock.instant());
        lookup = () -> payment("PARTIAL_CANCELED", 70000, "sample", used);
        for (long admin : List.of(9002L, 9001L)) {
            review(CANCEL_UNMATCHED, admin);
            assertThat(order().getUnmatchedCancelBalance()).isEqualTo(70000L);
            clock.advance(WAIT);
        }
        assertThat(keys).hasSize(3);
        assertThat(keys.get(1)).isNotEqualTo(keys.get(0)).isEqualTo(keys.get(2));
        lookup = () -> payment("PARTIAL_CANCELED", 60000, "sample", used,
                new Cancellation("test", "또 다른 취소", 10000, "DONE", NOW));
        review(CANCEL_UNMATCHED, 9002);
        assertThat(keys).hasSize(3);
        assertStored(CHECK_REQUIRED);
    }

    @Test
    @DisplayName("승인 16일 뒤에도 첫 취소를 보내고 그때부터 15일이 지나면 조회만 한다")
    void deadline() {
        clock.advance(Duration.ofDays(16));
        review(CANCEL_UNMATCHED, 9001);
        clock.advance(Duration.ofDays(14));
        review(CANCEL_UNMATCHED, 9001);
        clock.advance(Duration.ofDays(2));
        review(CANCEL_UNMATCHED, 9001);
        verify(gateway, times(3)).lookup("sample");
        assertThat(keys).hasSize(2).containsOnly(keys.getFirst());
        assertStored(CHECK_REQUIRED);
    }

    @Test
    @DisplayName("5분 뒤 다른 관리자가 이어받으면 첫 요청의 늦은 성공으로 주문과 기록을 바꾸지 않는다")
    void late() {
        // 금액은 맞지만 간편결제라 입금하지 않은 승인이, 이어받을 때는 값이 모두 맞게 조회된다.
        lookup = () -> new Payment("first", "sample", "KRW", 100000, 100000, "카드", true, "DONE", NOW, true, List.of());
        cancel = () -> {
            clock.advance(WAIT);
            lookup = () -> payment("DONE", 100000, "sample");
            cancel = () -> LOST;
            assertThat(review(CANCEL_UNMATCHED, 9002)).isEqualTo(CHECK_REQUIRED);
            return payment("CANCELED", 0, "sample");
        };
        assertThat(review(CANCEL_UNMATCHED, 9001)).isEqualTo(CHECK_REQUIRED);
        assertThat(order().getReconciledBy()).isEqualTo(9002L);
        assertThat(order().getReconcileReason()).isEqualTo("확인9002");
        assertThat(keys).hasSize(2).containsOnly(keys.getFirst());
        assertStored(CHECK_REQUIRED);
    }

    @Test
    @DisplayName("취소 시작 전 조회한 거래 없음과 뒤에 도착한 정상 승인으로는 주문을 닫거나 입금하지 않는다")
    void noClose() {
        lookup = () -> {
            lookup = () -> payment("DONE", 90000, "sample");
            review(CANCEL_UNMATCHED, 9002);
            return new Failure(FailureType.CHECK_REQUIRED, "NOT_FOUND_PAYMENT");
        };
        review(CLOSE_NOT_FOUND, 9001);
        assertStored(CHECK_REQUIRED);
        lookup = () -> payment("DONE", 100000, "sample");
        review(CHECK, 9001);
        assertThat(keys).hasSize(1);
        assertStored(CHECK_REQUIRED);
    }

    @Test
    @DisplayName("다른 담당자가 거래 없음으로 먼저 끝낸 주문은 늦게 확인한 승인으로 취소하지 않고 끝낸 기록도 바꾸지 않는다")
    void closedFirst() {
        lookup = () -> {
            lookup = () -> new Failure(FailureType.CHECK_REQUIRED, "NOT_FOUND_PAYMENT");
            assertThat(review(CLOSE_NOT_FOUND, 9002)).isEqualTo(FAILED);
            return payment("DONE", 90000, "sample");
        };
        assertThat(review(CANCEL_UNMATCHED, 9001)).isEqualTo(FAILED);
        assertThat(keys).isEmpty();
        assertThat(order().getUnmatchedCancelStartedAt()).isNull();
        assertThat(order().getResultCode()).isEqualTo("STORE_CHECKED_NOT_FOUND_PAYMENT");
        assertThat(order().getReconciledBy()).isEqualTo(9002L);
        assertThat(order().getReconcileReason()).isEqualTo("확인9002");
    }

    @Test
    @DisplayName("취소 중 자동 조회와 담당자 조회가 겹치면 먼저 확인한 전액 취소만 저장한다")
    void overlap() {
        cancel = () -> {
            lookup = () -> {
                lookup = () -> payment("CANCELED", 0, "sample");
                assertThat(review(CHECK, 9002)).isEqualTo(FAILED);
                return payment("DONE", 100000, "sample");
            };
            checks.check(81);
            assertStored(FAILED);
            return REJECTED;
        };
        assertThat(review(CANCEL_UNMATCHED, 9001)).isEqualTo(FAILED);
        assertThat(order().getUnmatchedCancelStartedAt()).isEqualTo(clock.instant().truncatedTo(ChronoUnit.MICROS));
        assertThat(keys).hasSize(1);
        assertStored(FAILED);
    }
}
