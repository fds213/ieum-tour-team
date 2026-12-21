package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.PaymentPlan.DEPOSIT;
import static com.ieumtour.reservation.entity.PaymentPlan.FULL;
import static com.ieumtour.reservation.entity.PaymentStatus.PAID;
import static com.ieumtour.reservation.entity.PaymentStatus.UNPAID;
import static com.ieumtour.reservation.entity.ReservationStatus.CANCELLED;
import static com.ieumtour.reservation.entity.ReservationStatus.COMPLETED;
import static com.ieumtour.reservation.entity.ReservationStatus.CONFIRMED;
import static com.ieumtour.reservation.entity.ReservationStatus.REJECTED;
import static com.ieumtour.reservation.entity.ReservationStatus.REQUESTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;

import com.ieumtour.product.dto.AdminDepartureCancelRequest;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.service.AdminDepartureService;
import com.ieumtour.reservation.dto.AdminPaymentRequest;
import com.ieumtour.reservation.dto.AdminRefundRequest;
import com.ieumtour.reservation.dto.AdminReservationStatusRequest;
import com.ieumtour.reservation.dto.ReservationCreateRequest;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import com.ieumtour.reservation.service.ReservationAlimtalkMessage.Type;
import com.ieumtour.reservation.service.ReservationApplyService.Applied;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql({"/member/fixtures.sql", "/reservation/apply-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        executionPhase = AFTER_TEST_METHOD)
@RecordApplicationEvents
class ReservationAlimtalkTest {

    private static final String PHONE = "01012345678";
    private static final Instant FIRST_DUE = Instant.parse("2026-12-03T12:00:00+09:00");
    private static final Instant BALANCE_DUE = Instant.parse("2026-12-06T23:59:59+09:00");

    @Autowired ReservationApplyService applications;
    @Autowired ReservationUnpaidReleaseService release;
    @Autowired MovableClock clock;
    @Autowired AdminReservationService reservations;
    @Autowired AdminPaymentService payments;
    @Autowired AdminRefundService refunds;
    @Autowired AdminDepartureService departures;
    @Autowired TransactionTemplate transaction;
    @Autowired ApplicationEvents events;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean FakeReservationAlimtalkSender sender;

    /** 신청 시각을 12월 1일 낮 12시로 되돌린다. */
    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    /** 발송 순간에 다른 DB 연결에서 보이는 예약 상태를 차례로 기록한다. */
    private List<String> observeStatusesAtSend() {
        var reader = new TransactionTemplate(transaction.getTransactionManager());
        reader.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var visibleStatuses = new ArrayList<String>();
        doAnswer(call -> {
            ReservationAlimtalkMessage message = call.getArgument(0);
            visibleStatuses.add(reader.execute(status -> jdbc.queryForObject(
                    "select status from reservation where reservation_no = ?", String.class, message.reservationNo())));
            return call.callRealMethod();
        }).when(sender).send(any());
        return visibleStatuses;
    }

    @Test
    @DisplayName("예약금 방식 접수와 입금 전 확정, 직접 취소를 각각 커밋 뒤 한 번씩 알린다")
    void sendsOnlyAfterCommit() {
        var visibleStatuses = observeStatusesAtSend();
        Applied applied = transaction.execute(status -> {
            var result = apply(DEPOSIT);
            verifyNoInteractions(sender);
            return result;
        });
        assertSent(message(applied, Type.REQUESTED, 100_000L, FIRST_DUE));
        transaction.executeWithoutResult(status -> {
            confirm(applied);
            verifyNoInteractions(sender);
        });
        assertSent(message(applied, Type.CONFIRMED, null, null));
        transaction.executeWithoutResult(status -> {
            reservations.changeStatus(applied.reservationId(), new AdminReservationStatusRequest(
                    CONFIRMED, UNPAID, CANCELLED, "담당자 사유"), 9001);
            verifyNoInteractions(sender);
        });
        assertSent(message(applied, Type.CANCELLED, null, null));
        assertThat(visibleStatuses).containsExactly("REQUESTED", "CONFIRMED", "CANCELLED");
    }

    @Test
    @DisplayName("미입금 자동 해제는 18시 전에는 건너뛰고 취소 커밋 뒤 한 번만 알린다")
    void unpaidReleaseAfterCommit() {
        var applied = apply(FULL);
        long id = applied.reservationId();
        clearInvocations(sender);
        var visibleStatuses = observeStatusesAtSend();
        clock.advance(Duration.ofDays(2)); // 12월 3일 낮 12시 마감
        release.releaseIfOverdue(id);
        verifyNoInteractions(sender);
        clock.advance(Duration.ofHours(6));
        transaction.executeWithoutResult(status -> {
            release.releaseIfOverdue(id);
            verifyNoInteractions(sender);
        });
        assertSent(message(applied, Type.CANCELLED, null, null));
        assertThat(visibleStatuses).containsExactly("CANCELLED");
        release.releaseIfOverdue(id);
        verifyNoInteractions(sender);
    }

    @Test
    @DisplayName("미입금 자동 해제로 취소 알림을 요청한 뒤 저장을 되돌리면 발송하지 않는다")
    void unpaidReleaseRollback() {
        var applied = apply(FULL);
        clearInvocations(sender);
        events.clear();
        clock.advance(Duration.ofHours(54)); // 12월 3일 18시
        transaction.executeWithoutResult(status -> {
            release.releaseIfOverdue(applied.reservationId());
            assertThat(events.stream(ReservationAlimtalkMessage.class))
                    .containsExactly(message(applied, Type.CANCELLED, null, null));
            verifyNoInteractions(sender);
            status.setRollbackOnly();
        });
        verifyNoInteractions(sender);
    }

    @Test
    @DisplayName("접수·확정·첫 부분 입금까지 한 뒤 되돌리면 발송하지 않는다")
    void rollback() {
        transaction.executeWithoutResult(status -> {
            var applied = apply(DEPOSIT);
            confirm(applied);
            payments.register(applied.reservationId(), payment(30_000), 9001);
            assertThat(events.stream(ReservationAlimtalkMessage.class)).hasSize(4);
            verifyNoInteractions(sender);
            status.setRollbackOnly();
        });
        verifyNoInteractions(sender);
        assertThat(jdbc.queryForObject("select count(*) from reservation", Integer.class)).isZero();
    }

    @Test
    @DisplayName("10만 원 중 3만 원을 받으면 잔금 7만 원도 안내하고 재전송·정정에는 알리지 않는다")
    void paymentAndBalance() {
        jdbc.update("update departure_price set price = 100000 where departure_id = 4001 and age_type = 'ADULT'");
        var applied = apply(FULL, 100_000);
        long id = applied.reservationId();
        assertSent(message(applied, Type.REQUESTED, 100_000L, FIRST_DUE));
        var request = payment(30_000);
        transaction.executeWithoutResult(status -> {
            payments.register(id, request, 9001);
            verifyNoInteractions(sender);
        });
        assertSent(message(applied, Type.PAYMENT, 30_000L, null), message(applied, Type.BALANCE, 70_000L, FIRST_DUE));
        payments.register(id, request, 9001);
        verifyNoInteractions(sender);
        payments.register(id, payment(20_000), 9001);
        assertSent(message(applied, Type.PAYMENT, 20_000L, null));
        var last = payments.register(id, payment(50_000), 9001);
        assertSent(message(applied, Type.PAYMENT, 50_000L, null));
        payments.voidPayment(id, last.id(), "입금 정정", 9001);
        verifyNoInteractions(sender);
    }

    @Test
    @DisplayName("입금을 모두 정정한 뒤 새로 일부를 받으면 정정액과 추가요금을 제외한 잔금을 다시 알린다")
    void excludesVoidedAndExtraPayments() {
        var applied = apply(DEPOSIT);
        long id = applied.reservationId();
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (?, 'EXTRA', 'BANK_TRANSFER', 5000, now())
                """, id);
        clearInvocations(sender);
        var first = payments.register(id, payment(80_000), 9001);
        assertSent(message(applied, Type.PAYMENT, 80_000L, null),
                message(applied, Type.BALANCE, 420_000L, BALANCE_DUE));
        assertThat(payments.voidPayment(id, first.id(), "금액 정정", 9001).paymentStatus()).isEqualTo(UNPAID);
        verifyNoInteractions(sender);
        payments.register(id, payment(90_000), 9001);
        assertSent(message(applied, Type.PAYMENT, 90_000L, null),
                message(applied, Type.BALANCE, 410_000L, BALANCE_DUE));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("예약금 방식은 잔금 기한을 쓰고 환불 등록으로 취소할 때만 한 번 알린다")
    void refundCancellation(CapturedOutput output) {
        var applied = apply(DEPOSIT);
        clearInvocations(sender);
        payments.register(applied.reservationId(), payment(100_000), 9001);
        assertSent(message(applied, Type.PAYMENT, 100_000L, null),
                message(applied, Type.BALANCE, 400_000L, BALANCE_DUE));
        var refund = refunds.create(applied.reservationId(), new AdminRefundRequest.Create(REQUESTED,
                CANCELLED, ReasonType.AGENCY, "내부 사유", BigDecimal.valueOf(100_000), BigDecimal.ZERO), 9001);
        assertSent(message(applied, Type.CANCELLED, null, null));
        refunds.complete(refund.id(), new AdminRefundRequest.Complete(
                RefundStatus.PENDING, RefundStatus.DONE, "시험은행", "12345678", "시험자"), 9001);
        verifyNoInteractions(sender);
        assertThat(output.getAll()).contains("종류=PAYMENT 모의 발송 성공", "종류=BALANCE 모의 발송 성공",
                        "종류=CANCELLED 모의 발송 성공")
                .doesNotContain("시험예약자", PHONE, applied.reservationNo(), "내부 사유", "ReservationAlimtalkMessage");
    }

    @Test
    @DisplayName("입금을 받은 뒤 거절해 전액을 환불해도 취소 알림을 보내지 않는다")
    void refundRejection() {
        var applied = apply(DEPOSIT);
        payments.register(applied.reservationId(), payment(100_000), 9001);
        clearInvocations(sender);
        var refund = refunds.create(applied.reservationId(), new AdminRefundRequest.Create(REQUESTED,
                REJECTED, ReasonType.AGENCY, "거절", BigDecimal.valueOf(100_000), BigDecimal.ZERO), 9001);
        refunds.complete(refund.id(), new AdminRefundRequest.Complete(
                RefundStatus.PENDING, RefundStatus.DONE, "시험은행", "12345678", "시험자"), 9001);
        verifyNoInteractions(sender);
    }

    @Test
    @DisplayName("거절과 여행완료 되돌리기는 알리지 않고 첫 입금으로 완납하면 입금만 알린다")
    void rejectionAndCompletion() {
        var rejected = apply(FULL);
        var applied = apply(FULL);
        clearInvocations(sender);
        reservations.changeStatus(rejected.reservationId(),
                new AdminReservationStatusRequest(REQUESTED, UNPAID, REJECTED, "거절"), 9001);
        verifyNoInteractions(sender);
        confirm(applied);
        assertSent(message(applied, Type.CONFIRMED, null, null));
        long id = applied.reservationId();
        payments.register(id, payment(500_000), 9001);
        assertSent(message(applied, Type.PAYMENT, 500_000L, null));
        jdbc.update("update travel_departure set departure_date = '2026-12-01', return_date = '2026-12-01' where id = 4001");
        reservations.changeStatus(id, new AdminReservationStatusRequest(CONFIRMED, PAID, COMPLETED, "완료"), 9001);
        reservations.changeStatus(id, new AdminReservationStatusRequest(COMPLETED, PAID, CONFIRMED, "정정"), 9001);
        verifyNoInteractions(sender);
    }

    @Test
    @DisplayName("세 건 중 두 건에 취소 알림을 요청한 뒤 좌석 반환에 실패하면 0건, 성공하면 2건만 보낸다")
    void departureCancellation() {
        var first = apply(FULL);
        var second = apply(FULL);
        var cancelled = apply(FULL);
        reservations.changeStatus(cancelled.reservationId(),
                new AdminReservationStatusRequest(REQUESTED, UNPAID, CANCELLED, "직접 취소"), 9001);
        clearInvocations(sender);
        events.clear();
        var request = new AdminDepartureCancelRequest(DepartureStatus.OPEN, ReasonType.AGENCY, "2026-12-20");
        jdbc.update("update travel_departure set reserved_pax = 1 where id = 4001");
        assertThatThrownBy(() -> departures.cancel(4001, request, 9001))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("많이 풀 수 없다");
        var one = message(first, Type.CANCELLED, null, null);
        var two = message(second, Type.CANCELLED, null, null);
        assertThat(events.stream(ReservationAlimtalkMessage.class)).containsExactlyInAnyOrder(one, two);
        verifyNoInteractions(sender);
        jdbc.update("update travel_departure set reserved_pax = 7 where id = 4001");
        departures.cancel(4001, request, 9001);
        assertSent(one, two);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("발송 실패 뒤에도 확정·입금은 남고 다음 알림은 전송하며 로그에 개인정보·사유를 담지 않는다")
    void failureAndPrivacy(CapturedOutput output) {
        var applied = apply(FULL);
        String number = applied.reservationNo();
        var failure = new IllegalStateException("시험예약자 " + PHONE + " " + number);
        doThrow(failure).when(sender).send(any());
        confirm(applied);
        assertThat(jdbc.queryForObject("select status from reservation where id = ?",
                String.class, applied.reservationId())).isEqualTo("CONFIRMED");
        assertSent(message(applied, Type.REQUESTED, 500_000L, FIRST_DUE), message(applied, Type.CONFIRMED, null, null));
        doThrow(failure).doCallRealMethod().when(sender).send(any());
        payments.register(applied.reservationId(), payment(100_000), 9001);
        assertSent(message(applied, Type.PAYMENT, 100_000L, null), message(applied, Type.BALANCE, 400_000L, FIRST_DUE));
        assertThat(jdbc.queryForObject("select payment_status from reservation where id = ?",
                String.class, applied.reservationId())).isEqualTo("DEPOSIT_PAID");
        assertThat(output.getAll()).contains("종류=REQUESTED 모의 발송 성공", "종류=CONFIRMED 모의 발송 실패",
                        "종류=PAYMENT 모의 발송 실패", "종류=BALANCE 모의 발송 성공")
                .doesNotContain("시험예약자", PHONE, number, "담당자 사유", "ReservationAlimtalkMessage");
        assertThat(message(applied, Type.REQUESTED, 500_000L, FIRST_DUE).toString()).doesNotContain(PHONE, number);
    }

    /** 시험 상품의 기본 가격으로 신청한다. */
    private Applied apply(PaymentPlan plan) {
        return apply(plan, 500_000);
    }

    /** 성인 한 명을 신청한다. 예약자와 여행자의 연락처를 다르게 둔다. */
    private Applied apply(PaymentPlan plan, long total) {
        var traveler = new ReservationCreateRequest.TravelerInput(AgeType.ADULT, "시험여행자",
                LocalDate.of(1990, 1, 1), Gender.FEMALE, "01055554444", null);
        return applications.apply(new ReservationCreateRequest(4001L, plan, null, BigDecimal.valueOf(total),
                plan == DEPOSIT ? BigDecimal.valueOf(100_000) : null, "시험예약자", PHONE, "test@example.com",
                List.of(traveler), null, List.of(4101L, 4102L, 4103L), false, null));
    }

    /** 관리자가 입금 전에 확정한다. */
    private void confirm(Applied applied) {
        reservations.changeStatus(applied.reservationId(),
                new AdminReservationStatusRequest(REQUESTED, UNPAID, CONFIRMED, "담당자 사유"), 9001);
    }

    /** 새 입금 요청마다 다른 요청 번호를 쓴다. */
    private AdminPaymentRequest.Register payment(long amount) {
        return new AdminPaymentRequest.Register(Payment.Type.DEPOSIT, BigDecimal.valueOf(amount), "입금자",
                OffsetDateTime.parse("2026-12-01T12:00:00+09:00"), UUID.randomUUID());
    }

    /** 예약번호와 예약자 연락처를 포함해 기대하는 알림 한 건을 만든다. */
    private ReservationAlimtalkMessage message(Applied applied, Type type, Long amount, Instant dueAt) {
        return new ReservationAlimtalkMessage(type, PHONE, applied.reservationNo(), amount, dueAt);
    }

    /** 이전 확인 이후 발송기에 전달한 모든 알림의 내용과 건수를 비교한다. */
    private void assertSent(ReservationAlimtalkMessage... expected) {
        var messages = ArgumentCaptor.forClass(ReservationAlimtalkMessage.class);
        verify(sender, times(expected.length)).send(messages.capture());
        assertThat(messages.getAllValues()).containsExactlyInAnyOrder(expected);
        clearInvocations(sender);
    }
}
