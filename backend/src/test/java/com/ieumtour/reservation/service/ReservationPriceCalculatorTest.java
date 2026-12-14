package com.ieumtour.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.Product;
import com.ieumtour.reservation.dto.ReservationPriceResult;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ReservationPriceCalculatorTest {

    private final ReservationPriceCalculator calculator = new ReservationPriceCalculator();

    @Test
    @DisplayName("정액 예약금: 유아 가격이 1인 예약금보다 싸면 유아 가격만큼만 예약금으로 잡는다")
    void calculateFixedDepositCappedByUnitPrice() {
        // frontend/src/utils/estimate.js 예시와 같은 입력·결과
        Map<AgeType, Long> unitPrices = Map.of(
                AgeType.ADULT, 489_000L,
                AgeType.CHILD, 390_000L,
                AgeType.INFANT, 50_000L
        );
        Map<AgeType, Integer> paxCounts = Map.of(
                AgeType.ADULT, 2,
                AgeType.CHILD, 0,
                AgeType.INFANT, 1
        );

        ReservationPriceResult result = calculator.calculate(
                unitPrices, paxCounts, DepositType.FIXED, 100_000L, null
        );

        assertThat(result.totalAmount()).isEqualTo(1_028_000L);
        assertThat(result.depositAmount()).isEqualTo(250_000L);
        assertThat(result.unitPrices())
                .containsOnlyKeys(AgeType.ADULT, AgeType.INFANT)
                .containsEntry(AgeType.ADULT, 489_000L)
                .containsEntry(AgeType.INFANT, 50_000L);
    }

    @Test
    @DisplayName("정액 예약금: 모든 연령 가격이 1인 예약금 이상이면 1인 예약금에 인원수를 곱해 합산한다")
    void calculateFixedDepositNormal() {
        Map<AgeType, Long> unitPrices = Map.of(
                AgeType.ADULT, 489_000L,
                AgeType.CHILD, 390_000L
        );
        Map<AgeType, Integer> paxCounts = Map.of(
                AgeType.ADULT, 2,
                AgeType.CHILD, 1
        );

        ReservationPriceResult result = calculator.calculate(
                unitPrices, paxCounts, DepositType.FIXED, 100_000L, null
        );

        assertThat(result.totalAmount()).isEqualTo(1_368_000L);
        assertThat(result.depositAmount()).isEqualTo(300_000L);
    }

    @Test
    @DisplayName("비율 예약금: 총액의 N%를 계산하고 원 단위 아래는 버린다")
    void calculateRateDepositTruncatesBelowWon() {
        // estimate.js: Math.floor((333333 * 10) / 100) == 33333
        Map<AgeType, Long> unitPrices = Map.of(AgeType.ADULT, 333_333L);
        Map<AgeType, Integer> paxCounts = Map.of(AgeType.ADULT, 1);

        ReservationPriceResult result = calculator.calculate(
                unitPrices, paxCounts, DepositType.RATE, null, 10
        );

        assertThat(result.totalAmount()).isEqualTo(333_333L);
        assertThat(result.depositAmount()).isEqualTo(33_333L);
    }

    @Test
    @DisplayName("연령별 단가와 인원의 곱이 long 범위를 넘으면 400 INVALID_INPUT 예외가 난다")
    void calculateUnitPriceOverflowThrows400() {
        assertInvalidTravelers(() -> calculator.calculate(
                Map.of(AgeType.ADULT, Long.MAX_VALUE),
                Map.of(AgeType.ADULT, 2), DepositType.FIXED, 0L, null
        ));
    }

    @Test
    @DisplayName("연령별 금액의 합이 long 범위를 넘으면 400 INVALID_INPUT 예외가 난다")
    void calculateTotalAmountOverflowThrows400() {
        assertInvalidTravelers(() -> calculator.calculate(
                Map.of(AgeType.ADULT, Long.MAX_VALUE, AgeType.CHILD, 1L),
                Map.of(AgeType.ADULT, 1, AgeType.CHILD, 1), DepositType.FIXED, 0L, null
        ));
    }

    @Test
    @DisplayName("상한 바로 아래 총액의 99% 예약금은 원 미만을 버려 화면 계산(estimate.js)과 같다")
    void calculateLargeRateDepositTruncatesBelowWon() {
        // estimate.js: Math.floor((99_999_999_999 * 99) / 100) == 98_999_999_999
        ReservationPriceResult result = calculator.calculate(
                Map.of(AgeType.ADULT, 99_999_999_999L),
                Map.of(AgeType.ADULT, 1), DepositType.RATE, null, 99
        );

        assertThat(result.depositAmount()).isEqualTo(98_999_999_999L);
    }

    @Test
    @DisplayName("화면과 1원 어긋나던 금액(#104)은 총액 상한 밖이라 400(travelers) 예외가 난다")
    void calculateReportedAmountOverLimitThrows400() {
        assertInvalidTravelers(() -> calculator.calculate(
                Map.of(AgeType.ADULT, 9_007_199_254_740_989L),
                Map.of(AgeType.ADULT, 1), DepositType.RATE, null, 99
        ));
    }

    @Test
    @DisplayName("화면 예상 총액과 서버 계산 총액이 같으면 통과한다")
    void verifyExpectedTotalMatches() {
        assertThatCode(() -> calculator.verifyExpectedTotal(1_028_000L, 1_028_000L))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("화면 예상 총액과 서버 계산 총액이 다르면 409 RESERVATION_PRICE_CHANGED 예외가 난다")
    void verifyExpectedTotalMismatchThrows409() {
        assertThatThrownBy(() -> calculator.verifyExpectedTotal(1_028_000L, 1_000_000L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException be = (BusinessException) ex;
                    assertThat(be.getErrorCode()).isEqualTo(ReservationErrorCode.RESERVATION_PRICE_CHANGED);
                    assertThat(be.getErrorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                });
    }

    @Test
    @DisplayName("출발건 가격표에 없는 연령 구분을 신청하면 400 INVALID_INPUT 예외가 난다")
    void calculateMissingAgeTypeThrows400() {
        Map<AgeType, Long> unitPrices = Map.of(AgeType.ADULT, 489_000L);
        Map<AgeType, Integer> paxCounts = Map.of(
                AgeType.ADULT, 1,
                AgeType.CHILD, 1
        );

        assertInvalidTravelers(() -> calculator.calculate(
                unitPrices, paxCounts, DepositType.FIXED, 100_000L, null
        ));
    }

    @Test
    @DisplayName("판매가가 정액 예약금보다 싸면 총액과 예약금 모두 판매가로 계산한다")
    void calculateFromProductUsesSalePriceAsDepositCap() {
        Product product = mock(Product.class);
        when(product.getDepositType()).thenReturn(DepositType.FIXED);
        when(product.getDepositAmount()).thenReturn(90_000L);
        DeparturePrice adultPrice = mock(DeparturePrice.class);
        when(adultPrice.getAgeType()).thenReturn(AgeType.ADULT);
        when(adultPrice.getPrice()).thenReturn(80_000L);

        ReservationPriceResult result = calculator.calculate(
                product, List.of(adultPrice), Map.of(AgeType.ADULT, 1));

        assertThat(result.totalAmount()).isEqualTo(80_000L);
        assertThat(result.depositAmount()).isEqualTo(80_000L);
        assertThat(result.unitPrices()).containsExactly(Map.entry(AgeType.ADULT, 80_000L));
    }

    @Test
    @DisplayName("예약 총액이 상한 1,000억 원과 같으면 계산하고, 비율 예약금은 원 아래를 버린다")
    void calculateTotalAtLimit() {
        ReservationPriceResult result = calculator.calculate(
                Map.of(AgeType.ADULT, 100_000_000L, AgeType.CHILD, 99_999_999L, AgeType.INFANT, 1L),
                Map.of(AgeType.ADULT, 999, AgeType.CHILD, 1, AgeType.INFANT, 1),
                DepositType.RATE, null, 99
        );

        assertThat(result.totalAmount()).isEqualTo(100_000_000_000L);
        assertThat(result.depositAmount()).isEqualTo(99_000_000_000L);
    }

    @Test
    @DisplayName("연령별 금액을 합한 총액이 상한을 1원이라도 넘으면 400(travelers) 예외가 난다")
    void calculateTotalOverLimitThrows400() {
        assertInvalidTravelers(() -> calculator.calculate(
                Map.of(AgeType.ADULT, 100_000_000L, AgeType.INFANT, 1L),
                Map.of(AgeType.ADULT, 1000, AgeType.INFANT, 1),
                DepositType.FIXED, 100_000L, null
        ));
    }

    // 여행자 입력 오류의 코드와 필드 이름을 확인한다.
    private void assertInvalidTravelers(ThrowingCallable calculate) {
        assertThatThrownBy(calculate).isInstanceOfSatisfying(BusinessException.class, ex -> {
            assertThat(ex.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
            assertThat(ex.getErrorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(ex.getFieldErrors()).hasSize(1);
            assertThat(ex.getFieldErrors().get(0).field()).isEqualTo("travelers");
        });
    }
}
