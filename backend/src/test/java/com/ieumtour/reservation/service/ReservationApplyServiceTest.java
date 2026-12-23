package com.ieumtour.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse.FieldErrorDetail;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.reservation.dto.ReservationCreateRequest;
import com.ieumtour.reservation.dto.ReservationCreateRequest.TravelerInput;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import com.ieumtour.reservation.service.ReservationApplyService.Applied;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/reservation/apply-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@Sql(statements = "delete from site_setting where setting_key = 'domestic_full_payment_limit_amount'",
        executionPhase = AFTER_TEST_METHOD)
class ReservationApplyServiceTest {

    // 성인 2 × 50만 + 아동 1 × 45만, 예약금은 1인 10만 × 3
    private static final long TOTAL = 1_450_000L;
    private static final long DEPOSIT = 300_000L;

    @Autowired
    ReservationApplyService service;

    @Autowired
    ReservationService reservationService;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("예약금 방식으로 신청하면 좌석을 잡고 금액·기한·약관 동의·첫 상태 이력을 저장한다")
    void appliesWithDeposit() {
        Applied applied = service.apply(request(4001L, PaymentPlan.DEPOSIT, TOTAL, DEPOSIT, adultsAndChild()));

        assertThat(applied.reservationNo()).matches("IE-261201-[2-9A-HJ-NP-Z]{6}");
        Map<String, Object> row = jdbc.queryForMap("""
                select reservation_no, total_amount, deposit_amount, deposit_due_at, balance_due_at,
                       status, payment_status, channel, occupied_seats
                from reservation where id = ?
                """, applied.reservationId());
        assertThat(row).containsEntry("reservation_no", applied.reservationNo())
                .containsEntry("total_amount", TOTAL)
                .containsEntry("deposit_amount", DEPOSIT)
                .containsEntry("status", "REQUESTED")
                .containsEntry("payment_status", "UNPAID")
                .containsEntry("channel", "WEB")
                .containsEntry("occupied_seats", 3);
        assertThat(toKorea(row.get("deposit_due_at"))).isEqualTo("2026-12-03T12:00:00+09:00");
        assertThat(toKorea(row.get("balance_due_at"))).isEqualTo("2026-12-06T23:59:59+09:00");
        assertThat(reservedPax(4001L)).isEqualTo(5 + 3);
        assertThat(jdbc.queryForList("select terms_id from terms_agreement where reservation_id = ?",
                Long.class, applied.reservationId())).containsExactlyInAnyOrder(4101L, 4102L, 4103L);
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history where reservation_id = ?",
                Integer.class, applied.reservationId())).isEqualTo(1);
    }

    @Test
    @DisplayName("전액 방식은 잔금 기한 없이 저장하고 예약금은 계산해 둔다")
    void appliesWithFull() {
        Applied applied = service.apply(request(4001L, PaymentPlan.FULL, TOTAL, null, adultsAndChild()));

        Map<String, Object> row = jdbc.queryForMap(
                "select deposit_amount, balance_due_at from reservation where id = ?", applied.reservationId());
        assertThat(row).containsEntry("deposit_amount", DEPOSIT).containsEntry("balance_due_at", null);
    }

    @ParameterizedTest
    @ValueSource(longs = {TOTAL, TOTAL + 1})
    @DisplayName("국내 총액이 기준과 같거나 작으면 예약금 신청을 거절하고 잡은 좌석을 되돌린다")
    void rejectsDomesticDepositAtOrBelowLimit(long limit) {
        setDomesticLimit(Long.toString(limit));

        assertThatThrownBy(() -> service.apply(request(4001L, PaymentPlan.DEPOSIT, TOTAL, DEPOSIT, adultsAndChild())))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
                    assertThat(e.getFieldErrors()).containsExactly(
                            new FieldErrorDetail("paymentPlan", "예약 총액이 기준 금액 이하여서 전액 결제만 가능합니다."));
                });
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("국내 총액이 기준보다 1원 많으면 예약금 신청을 받는다")
    void allowsDepositOneWonAboveLimit() {
        setDomesticLimit(Long.toString(TOTAL - 1));
        assertPaymentSaved(PaymentPlan.DEPOSIT);
    }

    @Test
    @DisplayName("국내 기준 금액이 비어 있으면 예약금 신청을 받는다")
    void allowsDepositWithoutLimit() {
        setDomesticLimit(null);
        assertPaymentSaved(PaymentPlan.DEPOSIT);
    }

    @Test
    @DisplayName("해외 상품은 총액이 국내 기준 이하여도 예약금 신청을 받는다")
    void allowsOverseasDeposit() {
        jdbc.update("update travel_product set region_type = 'OVERSEAS' where id = 401");
        jdbc.update("update terms set terms_type = 'OVERSEAS_TRAVEL' where id = 4103");
        setDomesticLimit(Long.toString(TOTAL + 1));
        assertPaymentSaved(PaymentPlan.DEPOSIT);
    }

    @Test
    @DisplayName("국내 총액이 기준 이하일 때 전액 신청은 받는다")
    void allowsDomesticFullPayment() {
        setDomesticLimit(Long.toString(TOTAL + 1));
        assertPaymentSaved(PaymentPlan.FULL);
    }

    @Test
    @DisplayName("국내 예약금 신청에서 총액이 바뀌면 기준 금액 오류보다 가격 변경을 먼저 알린다")
    void rejectsChangedTotalBeforeDomesticLimit() {
        setDomesticLimit(Long.toString(TOTAL));
        assertError(() -> service.apply(request(4001L, PaymentPlan.DEPOSIT, TOTAL + 1, DEPOSIT, adultsAndChild())),
                ReservationErrorCode.RESERVATION_PRICE_CHANGED, null);
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("화면이 본 총액이 서버 계산과 다르면 409이고 잡은 좌석도 되돌린다")
    void rejectsChangedTotal() {
        assertError(() -> service.apply(request(4001L, PaymentPlan.FULL, TOTAL - 1, null, adultsAndChild())),
                ReservationErrorCode.RESERVATION_PRICE_CHANGED, null);
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("예약금 방식에서 화면이 본 예약금이 서버 계산과 다르면 409다")
    void rejectsChangedDeposit() {
        assertError(() -> service.apply(request(4001L, PaymentPlan.DEPOSIT, TOTAL, DEPOSIT + 1, adultsAndChild())),
                ReservationErrorCode.RESERVATION_PRICE_CHANGED, null);
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("예약금 방식인데 예상 예약금이 없으면 expectedDepositAmount 칸 오류다")
    void rejectsMissingDeposit() {
        assertError(() -> service.apply(request(4001L, PaymentPlan.DEPOSIT, TOTAL, null, adultsAndChild())),
                null, "expectedDepositAmount");
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("가격표에 없는 연령이 섞이면 그 여행자 순서의 ageType 칸 오류이고 좌석을 되돌린다")
    void rejectsAgeTypeWithoutPrice() {
        List<TravelerInput> travelers = List.of(traveler(AgeType.ADULT), traveler(AgeType.INFANT));

        assertError(() -> service.apply(request(4001L, PaymentPlan.FULL, 500_000L, null, travelers)),
                null, "travelers[1].ageType");
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("잔금 기한이 첫 입금 기한보다 늦지 않은 출발건에 예약금 방식으로 신청하면 paymentPlan 칸 오류다")
    void rejectsDepositWhenBalanceDueTooEarly() {
        assertError(() -> service.apply(request(4002L, PaymentPlan.DEPOSIT, TOTAL, DEPOSIT, adultsAndChild())),
                null, "paymentPlan");
        assertNothingSaved(4002L);
    }

    @Test
    @DisplayName("예약금이 총액 이상이면 예약금 방식으로 신청할 수 없다")
    void rejectsDepositNotLessThanTotal() {
        jdbc.update("update travel_product set deposit_amount = 500000 where id = 401");

        assertError(() -> service.apply(request(4001L, PaymentPlan.DEPOSIT, 500_000L, 500_000L,
                List.of(traveler(AgeType.ADULT)))), null, "paymentPlan");
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("예약금 정액이 총액까지 오른 상태에서 이전 예약금으로 DEPOSIT을 제출하면 paymentPlan 오류보다 409 가격 변경을 먼저 알린다")
    void rejectsChangedDepositBeforeDepositNotLessThanTotal() {
        jdbc.update("update travel_product set deposit_amount = 500000 where id = 401");

        assertError(() -> service.apply(request(4001L, PaymentPlan.DEPOSIT, 500_000L, 100_000L,
                List.of(traveler(AgeType.ADULT)))), ReservationErrorCode.RESERVATION_PRICE_CHANGED, null);
        assertNothingSaved(4001L);
    }

    @Test
    @DisplayName("잔금 기한이 지나 전액만 가능한 출발건이어도 예약금이 바뀌었으면 paymentPlan 오류보다 409 가격 변경을 먼저 알린다")
    void rejectsChangedDepositBeforeBalanceDueTooEarly() {
        assertError(() -> service.apply(request(4002L, PaymentPlan.DEPOSIT, TOTAL, DEPOSIT - 1, adultsAndChild())),
                ReservationErrorCode.RESERVATION_PRICE_CHANGED, null);
        assertNothingSaved(4002L);
    }

    @Test
    @DisplayName("숨긴 상품의 출발건이면 좌석을 확보하기 전에 DEPARTURE_NOT_FOUND로 거절한다")
    void rejectsHiddenProduct() {
        assertError(() -> service.apply(request(4003L, PaymentPlan.FULL, TOTAL, null, adultsAndChild())),
                ProductErrorCode.DEPARTURE_NOT_FOUND, null);
        assertNothingSaved(4003L);
    }

    @ParameterizedTest
    @CsvSource({"false, true, 1", "true, false, 2"})
    @DisplayName("성인 1·유아 1 신청 뒤 설정이 바뀌어도 releaseSeats는 저장된 확보 좌석 수만 돌려준다")
    void releaseSeatsUsesSavedCountAfterSettingFlip(String before, String after, int seats) {
        jdbc.update("insert into departure_price (departure_id, age_type, price) values (4001, 'INFANT', 0)");
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', ?)", before);
        try {
            Applied applied = service.apply(request(4001L, PaymentPlan.FULL, 500_000L, null,
                    List.of(traveler(AgeType.ADULT), traveler(AgeType.INFANT))));
            assertThat(jdbc.queryForObject("select occupied_seats from reservation where id = ?",
                    Integer.class, applied.reservationId())).isEqualTo(seats);
            assertThat(reservedPax(4001L)).isEqualTo(5 + seats);

            jdbc.update("update site_setting set setting_value = ? where setting_key = 'infant_occupies_seat'", after);
            transaction.executeWithoutResult(status ->
                    reservationService.releaseSeats(reservationService.lockForRefund(applied.reservationId())));
            assertThat(reservedPax(4001L)).isEqualTo(5);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    // 신청 시점에 읽을 국내 전액 결제 기준을 시험 DB에 넣는다.
    private void setDomesticLimit(String amount) {
        jdbc.update("insert into site_setting (setting_key, setting_value) values (?, ?)",
                "domestic_full_payment_limit_amount", amount);
    }

    // 신청한 결제 방식이 그대로 저장됐는지 확인한다.
    private void assertPaymentSaved(PaymentPlan plan) {
        Applied applied = service.apply(request(4001L, plan, TOTAL,
                plan == PaymentPlan.DEPOSIT ? DEPOSIT : null, adultsAndChild()));
        assertThat(jdbc.queryForObject("select payment_plan from reservation where id = ?",
                String.class, applied.reservationId())).isEqualTo(plan.name());
    }

    // 오류 코드(없으면 INVALID_INPUT 칸 오류로 보고 칸 이름)를 확인한다.
    private static void assertError(ThrowingCallable call, Object errorCode, String field) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class, e -> {
            if (errorCode != null) {
                assertThat(e.getErrorCode()).isEqualTo(errorCode);
            } else {
                assertThat(e.getFieldErrors()).extracting(f -> f.field()).containsExactly(field);
            }
        });
    }

    // 예약이 남지 않았고 좌석 수가 처음(5) 그대로인지 확인한다.
    private void assertNothingSaved(long departureId) {
        assertThat(jdbc.queryForObject("select count(*) from reservation", Integer.class)).isZero();
        assertThat(reservedPax(departureId)).isEqualTo(5);
    }

    // 출발건의 잡힌 좌석 수.
    private int reservedPax(long departureId) {
        return jdbc.queryForObject("select reserved_pax from travel_departure where id = ?", Integer.class, departureId);
    }

    // DB의 timestamptz를 한국 시각 문자열로 바꾼다.
    private static OffsetDateTime toKorea(Object value) {
        return ((java.sql.Timestamp) value).toInstant().atOffset(ZoneOffset.ofHours(9));
    }

    // 성인 2명과 아동 1명.
    private static List<TravelerInput> adultsAndChild() {
        return List.of(traveler(AgeType.ADULT), traveler(AgeType.ADULT), traveler(AgeType.CHILD));
    }

    // 연령 말고는 올바른 여행자.
    private static TravelerInput traveler(AgeType ageType) {
        return new TravelerInput(ageType, "김이음", LocalDate.of(1985, 3, 2), Gender.FEMALE, "01012345678", "ieum@example.com");
    }

    // 출발건·결제 방식·예상 금액·여행자 말고는 올바른 신청.
    private static ReservationCreateRequest request(long departureId, PaymentPlan plan, long expectedTotal,
                                                    Long expectedDeposit, List<TravelerInput> travelers) {
        return new ReservationCreateRequest(departureId, plan, null, BigDecimal.valueOf(expectedTotal),
                expectedDeposit == null ? null : BigDecimal.valueOf(expectedDeposit), "김이음", "01012345678",
                "ieum@example.com", travelers, null, List.of(4101L, 4102L, 4103L), false, null);
    }
}
