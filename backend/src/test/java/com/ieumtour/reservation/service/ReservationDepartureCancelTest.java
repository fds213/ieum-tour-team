package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.Refund.ReasonType.AGENCY;
import static com.ieumtour.reservation.entity.Refund.ReasonType.MIN_PAX_NOT_MET;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.reservation.dto.AdminPaymentRequest;
import com.ieumtour.reservation.dto.ReservationCreateRequest;
import com.ieumtour.reservation.dto.ReservationDepartureCancelResult;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationDepartureCancelTest {

    @Autowired ReservationService reservations;
    @Autowired ReservationApplyService applications;
    @Autowired AdminPaymentService payments;
    @Autowired ReservationRefundService refunds;
    @Autowired ReservationRepository repository;
    @Autowired DepartureRepository departures;
    @Autowired TransactionTemplate transaction;
    @Autowired JdbcTemplate jdbc;

    @Test
    @DisplayName("출발 당일 예약확정과 여행완료가 섞이면 409로 출발건·좌석·예약·환불·이력을 모두 되돌린다")
    void completedTripRollsBackDeparture() {
        jdbc.update("update travel_departure set return_date = departure_date, reserved_pax = 4 where id = 1001");
        jdbc.update("update reservation set departure_id = 1001, status = 'CONFIRMED' where id = 7101");
        jdbc.update("update reservation set departure_id = 1001, status = 'COMPLETED' where id = 7103");
        pay(7101, "EXTRA", 5_000);
        pay(7103, "FULL", 450_000);
        var before = snapshot();

        assertThatThrownBy(() -> cancel(1001, AGENCY)).isInstanceOfSatisfying(BusinessException.class, error -> {
            assertThat(error.getErrorCode()).isEqualTo(ProductErrorCode.DEPARTURE_INVALID_STATUS);
            assertThat(error.getErrorCode().status()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(error.getMessage()).isEqualTo("여행완료 예약이 있어 행사취소할 수 없습니다. 출발건 상세에서 예약 목록을 확인해 주세요.");
        });
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("미입금과 추가요금만 낸 두 건을 취소하면 5,000원 한 건만 환불대기이고 재호출해도 그대로다")
    void extraOnlyAndRepeatedCancellation() {
        jdbc.update("update reservation set status = 'CONFIRMED', payment_status = 'UNPAID' where id = 7103");
        jdbc.update("update reservation set status = 'REJECTED' where id = 7105");
        pay(7103, "EXTRA", 5_000);

        assertThat(cancel(1011, MIN_PAX_NOT_MET)).isEqualTo(new ReservationDepartureCancelResult(2, 1));

        // 잡혀 있던 5석 가운데 7101(성인 2·유아 1)과 7103(성인 1)의 4석만 반환한다.
        assertThat(jdbc.queryForMap("select status, reserved_pax from travel_departure where id = 1011"))
                .containsEntry("status", "CANCELLED").containsEntry("reserved_pax", 1);
        assertThat(jdbc.queryForList("""
                select id || ':' || status || ':' || payment_status from reservation order by id
                """, String.class)).containsExactly("7101:CANCELLED:UNPAID", "7102:CONFIRMED:DEPOSIT_PAID",
                        "7103:CANCELLED:REFUND_PENDING", "7104:CANCELLED:UNPAID", "7105:REJECTED:UNPAID");
        assertThat(jdbc.queryForMap("select * from refund"))
                .containsEntry("reservation_id", 7103L).containsEntry("reason_type", "MIN_PAX_NOT_MET")
                .containsEntry("paid_total", 5_000L).containsEntry("cancel_fee", 0L)
                .containsEntry("refund_amount", 5_000L).containsEntry("status", "PENDING").containsEntry("created_by", 9001L);
        assertThat(jdbc.queryForList("""
                select reservation_id || ':' || field || ':' || from_value || ':' || to_value || ':' ||
                       changed_by_type || ':' || changed_by_id || ':' || reason
                from reservation_status_history order by id
                """, String.class)).containsExactly(
                        "7101:STATUS:REQUESTED:CANCELLED:ADMIN:9001:행사취소(인원 미달)",
                        "7103:STATUS:CONFIRMED:CANCELLED:ADMIN:9001:행사취소(인원 미달)",
                        "7103:PAYMENT_STATUS:UNPAID:REFUND_PENDING:ADMIN:9001:행사취소(인원 미달)");

        var after = snapshot();
        // 중복 요청을 막는 상품 쪽 검사와 별개로, 예약 메서드만 다시 불러도 중복 반영하지 않는다.
        var repeated = transaction.execute(status -> {
            departures.findByIdForUpdate(1011).orElseThrow();
            return reservations.cancelForDeparture(1011, MIN_PAX_NOT_MET, 9001);
        });
        assertThat(repeated).isEqualTo(new ReservationDepartureCancelResult(0, 0));
        assertThat(snapshot()).isEqualTo(after);
    }

    @Test
    @DisplayName("취소요청도 처리하고 정정된 입금을 제외한 일반 입금과 추가요금 전액을 돌려준다")
    void sumsActivePaymentsAndHonorsInfantSetting() {
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'false')");
        try {
            pay(7103, "FULL", 450_000);
            pay(7103, "EXTRA", 5_000);
            jdbc.update("""
                    insert into payment (reservation_id, payment_type, method, amount, paid_at, voided_at, voided_by, void_reason)
                    values (7103, 'DEPOSIT', 'BANK_TRANSFER', 10000, now(), now(), 9001, '중복')
                    """);
            assertThat(cancel(1011, AGENCY)).isEqualTo(new ReservationDepartureCancelResult(3, 1));
            assertThat(jdbc.queryForMap("select * from refund")).containsEntry("reservation_id", 7103L)
                    .containsEntry("refund_amount", 455_000L).containsEntry("reason_type", "AGENCY");
            assertThat(jdbc.queryForList("select reason from reservation_status_history where reservation_id = 7103",
                    String.class)).containsExactly("행사취소(여행사 사정)", "행사취소(여행사 사정)");
            assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class))
                    .isEqualTo(1);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    @Test
    @DisplayName("저장값 예약(0 포함)과 미기록(null) 예약이 섞인 행사취소는 예약별 반환 좌석을 합쳐 한 번에 돌려준다")
    void mixesSavedZeroAndNullReservations() {
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'true')");
        try {
            // 7101(성인 2·유아 1)은 false 때 2석 저장, 7103(성인 1)은 미기록(null → 1석), 7105(성인 1)은 0석 저장 → 합계 3석
            jdbc.update("update reservation set occupied_seats = 2 where id = 7101");
            jdbc.update("update reservation set occupied_seats = null where id = 7103");
            jdbc.update("update reservation set occupied_seats = 0 where id = 7105");

            assertThat(cancel(1011, AGENCY)).isEqualTo(new ReservationDepartureCancelResult(3, 0));
            assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class))
                    .isEqualTo(2);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    @Test
    @DisplayName("미기록(null) 유아 예약은 행사취소 시점의 유아 좌석 설정으로 대체 계산하고 저장값 예약은 저장값을 유지한다")
    void mixesNullInfantFallbackAndSavedSeats() {
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'false')");
        try {
            // 7101(성인 2·유아 1)은 미기록(null, false → 2석), 7103(성인 1)은 2석 저장, 7105(성인 1)은 0석 저장 → 합계 4석
            jdbc.update("update reservation set occupied_seats = null where id = 7101");
            jdbc.update("update reservation set occupied_seats = 2 where id = 7103");
            jdbc.update("update reservation set occupied_seats = 0 where id = 7105");

            assertThat(cancel(1011, AGENCY)).isEqualTo(new ReservationDepartureCancelResult(3, 0));
            assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class))
                    .isEqualTo(1);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    @Test
    @DisplayName("환불 메서드는 새 환불 번호나 빈 값만 돌려주고 예약의 결제상태와 이력을 건드리지 않는다")
    void returnsOnlyNewRefundId() {
        jdbc.update("update reservation set payment_status = 'UNPAID' where id = 7103");
        pay(7103, "EXTRA", 5_000);
        transaction.executeWithoutResult(status -> {
            departures.findByIdForUpdate(1011).orElseThrow().changeStatus(DepartureStatus.CANCELLED);
            reservations.lockReservation(7101).changeStatus(ReservationStatus.CANCELLED, 9001);
            Reservation paid = reservations.lockReservation(7103);
            paid.changeStatus(ReservationStatus.CANCELLED, 9001);
            assertThat(refunds.createDepartureRefund(7101, AGENCY, 9001)).isEmpty();
            var id = refunds.createDepartureRefund(7103, AGENCY, 9001);
            assertThat(id).contains(jdbc.queryForObject("select id from refund where reservation_id = 7103", Long.class));
            assertThat(paid.getPaymentStatus().name()).isEqualTo("UNPAID");
            assertThat(jdbc.queryForList("select * from reservation_status_history")).isEmpty();
            status.setRollbackOnly();
        });
    }

    @Test
    @Sql({"/member/fixtures.sql", "/reservation/apply-fixtures.sql"})
    @Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
            executionPhase = AFTER_TEST_METHOD)
    @DisplayName("먼저 끝난 신청은 취소에 포함하고, 취소 중 출발건을 미리 읽은 다른 신청은 좌석을 잡지 못한다")
    void concurrentApplicationRechecksDeparture() throws Exception {
        var traveler = new ReservationCreateRequest.TravelerInput(AgeType.ADULT, "시험 여행자",
                LocalDate.of(1990, 1, 1), Gender.FEMALE, "01000000000", null);
        var request = new ReservationCreateRequest(4001L, PaymentPlan.FULL, null, BigDecimal.valueOf(500_000L), null,
                "시험 예약자", "01000000000", "test@example.test", List.of(traveler), null,
                List.of(4101L, 4102L, 4103L), false, null);
        applications.apply(request);
        var read = new CompletableFuture<DepartureStatus>();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var late = transaction.execute(status -> {
                departures.findByIdForUpdate(4001).orElseThrow().changeStatus(DepartureStatus.CANCELLED);
                var attempt = executor.submit(() -> transaction.execute(inner -> {
                    read.complete(repository.findDeparture(4001).getStatus());
                    return applications.apply(request);
                }));
                assertThat(read.orTimeout(10, TimeUnit.SECONDS).join()).isEqualTo(DepartureStatus.OPEN);
                assertThat(reservations.cancelForDeparture(4001, AGENCY, 9001))
                        .isEqualTo(new ReservationDepartureCancelResult(1, 0));
                return attempt;
            });
            assertThatThrownBy(() -> late.get(10, TimeUnit.SECONDS)).cause()
                    .isInstanceOfSatisfying(BusinessException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo(ProductErrorCode.DEPARTURE_NOT_BOOKABLE));
        }
        assertThat(jdbc.queryForList("select status from reservation", String.class)).containsExactly("CANCELLED");
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(5);
    }

    @Test
    @DisplayName("입금 정정과 새 입금이 먼저면 행사취소는 예약 잠금을 기다렸다가 최신 금액으로 두 건을 환불한다")
    void waitsForPaymentChanges() throws Exception {
        long old = registerDeposit(35_000);
        pay(7103, "FULL", 450_000);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var cancellation = transaction.execute(status -> {
                payments.voidPayment(7101, old, "금액 정정", 9001);
                registerDeposit(30_000);
                var attempt = executor.submit(() -> cancel(1011, AGENCY));
                awaitBlockedWriter();
                return attempt;
            });
            assertThat(cancellation.get(10, TimeUnit.SECONDS)).isEqualTo(new ReservationDepartureCancelResult(3, 2));
        }
        assertThat(jdbc.queryForList("select refund_amount from refund order by reservation_id", Long.class))
                .containsExactly(30_000L, 450_000L);
        assertThat(jdbc.queryForList("""
                select from_value from reservation_status_history where field = 'PAYMENT_STATUS'
                and to_value = 'REFUND_PENDING' order by reservation_id
                """, String.class)).containsExactly("DEPOSIT_PAID", "PAID");
    }

    @Test
    @DisplayName("행사취소가 먼저면 입금 정정은 잠금을 기다린 뒤 거절되고 입금과 환불액이 그대로다")
    void cancellationBlocksPaymentCorrection() {
        long paymentId = registerDeposit(35_000);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var correction = transaction.execute(status -> {
                cancel(1011, AGENCY);
                var attempt = executor.submit(() -> payments.voidPayment(7101, paymentId, "중복", 9001));
                awaitBlockedWriter();
                return attempt;
            });
            assertThatThrownBy(() -> correction.get(10, TimeUnit.SECONDS)).cause()
                    .isInstanceOfSatisfying(BusinessException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo(ReservationErrorCode.PAYMENT_NOT_EDITABLE));
        }
        assertThat(jdbc.queryForObject("select amount from payment where voided_at is null", Long.class)).isEqualTo(35_000L);
        assertThat(jdbc.queryForObject("select refund_amount from refund", Long.class)).isEqualTo(35_000L);
    }

    /** A-32로 입금을 등록하고 정정할 때 쓸 번호를 돌려준다. */
    private long registerDeposit(long amount) {
        return payments.register(7101, new AdminPaymentRequest.Register(Payment.Type.DEPOSIT,
                BigDecimal.valueOf(amount), "시험 예약자", OffsetDateTime.parse("2026-12-01T11:00:00+09:00"),
                UUID.randomUUID()), 9001).id();
    }

    /** 먼저 잡은 잠금을 다른 연결이 실제로 기다리는지 PostgreSQL에서 확인한다. */
    private void awaitBlockedWriter() {
        for (int i = 0; i < 200; i++) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    select exists(select 1 from pg_stat_get_backend_idset() as b(id)
                        where pg_backend_pid() = any(pg_blocking_pids(pg_stat_get_backend_pid(b.id))))
                    """, Boolean.class))) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(25));
        }
        throw new AssertionError("예약 잠금을 기다리는 요청이 없습니다.");
    }

    @Test
    @DisplayName("환불 기록을 만든 뒤 좌석 반환에 실패해도 앞선 변경까지 모두 되돌린다")
    void failedSeatReleaseRollsBackRefunds() {
        jdbc.update("update travel_departure set reserved_pax = 1 where id = 1011");
        pay(7101, "EXTRA", 5_000);
        var before = snapshot();
        assertThatThrownBy(() -> cancel(1011, AGENCY)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("많이 풀 수 없다");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("출발건을 잠근 뒤 해당 예약만 번호 순으로 잠가 다른 트랜잭션에서 바꾸지 못한다")
    void locksOnlyReservationsOfDeparture() {
        var other = new TransactionTemplate(transaction.getTransactionManager());
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.executeWithoutResult(status -> {
            departures.findByIdForUpdate(1011).orElseThrow();
            assertThat(repository.findByDepartureForUpdate(1011)).extracting(Reservation::getId)
                    .containsExactly(7101L, 7103L, 7104L, 7105L);
            List<Long> unlocked = other.execute(inner ->
                    jdbc.queryForList("select id from reservation for update skip locked", Long.class));
            assertThat(unlocked).containsExactly(7102L);
        });
    }

    @Test
    @DisplayName("예약이 없으면 두 건수는 0이고 행사취소에 쓸 수 없는 사유는 거절한다")
    void emptyDepartureAndInvalidReason() {
        assertThatThrownBy(() -> cancel(1012, ReasonType.CUSTOMER))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
        assertThat(cancel(1012, AGENCY)).isEqualTo(new ReservationDepartureCancelResult(0, 0));
    }

    @Test
    @DisplayName("예약 일괄 취소와 환불 대기 생성 모두 호출자의 트랜잭션 없이 실행할 수 없다")
    void requiresCallerTransaction() {
        assertThatThrownBy(() -> reservations.cancelForDeparture(1011, AGENCY, 9001))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> refunds.createDepartureRefund(7101, AGENCY, 9001))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    /** 상품 쪽 순서대로 출발건을 잠그고 상태를 바꾼 뒤 같은 트랜잭션에서 예약 메서드를 부른다. */
    private ReservationDepartureCancelResult cancel(long departureId, ReasonType reason) {
        return transaction.execute(status -> {
            departures.findByIdForUpdate(departureId).orElseThrow().changeStatus(DepartureStatus.CANCELLED);
            return reservations.cancelForDeparture(departureId, reason, 9001);
        });
    }

    /** 정정되지 않은 입금을 한 건 넣는다. */
    private void pay(long id, String type, long amount) {
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (?, ?, 'BANK_TRANSFER', ?, now())
                """, id, type, amount);
    }

    /** 트랜잭션이 끝난 뒤 출발건과 좌석, 예약, 환불, 이력을 DB에서 직접 비교한다. */
    private List<List<Map<String, Object>>> snapshot() {
        return List.of(jdbc.queryForList("select * from travel_departure order by id"),
                jdbc.queryForList("select * from reservation order by id"),
                jdbc.queryForList("select * from refund order by id"),
                jdbc.queryForList("select * from reservation_status_history order by id"));
    }
}
