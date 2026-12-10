package com.ieumtour.reservation.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class ReservationPaymentRuleTest {

    private static final int RELEASE_DAYS = 2;
    private static final LocalDate DEPARTURE = LocalDate.of(2026, 12, 24);

    @Test
    @DisplayName("첫 입금 기한은 신청일에 해제 기간을 더한 날이다")
    void depositDueDateByRelease() {
        assertThat(ReservationPaymentRule.depositDueDate(LocalDate.of(2026, 12, 1), DEPARTURE, RELEASE_DAYS))
                .isEqualTo(LocalDate.of(2026, 12, 3));
    }

    @Test
    @DisplayName("출발이 가까우면 첫 입금 기한은 출발 전날을 넘지 않는다")
    void depositDueDateNotAfterDayBeforeDeparture() {
        assertThat(ReservationPaymentRule.depositDueDate(LocalDate.of(2026, 12, 22), DEPARTURE, RELEASE_DAYS))
                .isEqualTo(LocalDate.of(2026, 12, 23));
    }

    @Test
    @DisplayName("출발 당일 신청이면 첫 입금 기한은 신청일보다 앞서지 않는다")
    void depositDueDateNotBeforeRequestedDate() {
        assertThat(ReservationPaymentRule.depositDueDate(DEPARTURE, DEPARTURE, RELEASE_DAYS))
                .isEqualTo(DEPARTURE);
    }

    @Test
    @DisplayName("잔금 기한은 출발일에서 balanceDueDays를 뺀 날이다")
    void balanceDueDate() {
        assertThat(ReservationPaymentRule.balanceDueDate(DEPARTURE, 7)).isEqualTo(LocalDate.of(2026, 12, 17));
    }

    @Test
    @DisplayName("잔금 기한이 첫 입금 기한보다 늦으면 예약금 방식을 고를 수 있다")
    void canPayByDeposit() {
        // 첫 입금 기한 12-03, 잔금 기한 12-17
        assertThat(ReservationPaymentRule.canPayByDeposit(LocalDate.of(2026, 12, 1), DEPARTURE, 7, RELEASE_DAYS))
                .isTrue();
    }

    @Test
    @DisplayName("잔금 기한이 첫 입금 기한과 같은 날이면 예약금 방식을 고를 수 없고, 하루 늦으면 고를 수 있다")
    void canPayByDepositBoundary() {
        LocalDate today = LocalDate.of(2026, 12, 10); // 첫 입금 기한 12-12

        assertThat(ReservationPaymentRule.canPayByDeposit(today, DEPARTURE, 12, RELEASE_DAYS)).isFalse(); // 잔금 12-12
        assertThat(ReservationPaymentRule.canPayByDeposit(today, DEPARTURE, 11, RELEASE_DAYS)).isTrue(); // 잔금 12-13
    }

    @Test
    @DisplayName("출발 직전 신청은 잔금 기한이 이미 지나 예약금 방식을 고를 수 없다")
    void cannotPayByDepositRightBeforeDeparture() {
        // 첫 입금 기한 12-23, 잔금 기한 12-17
        assertThat(ReservationPaymentRule.canPayByDeposit(LocalDate.of(2026, 12, 22), DEPARTURE, 7, RELEASE_DAYS))
                .isFalse();
    }
}
