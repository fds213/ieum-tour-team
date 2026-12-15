package com.ieumtour.reservation.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** 결제 방식 날짜 규칙: 첫 입금 기한·잔금 기한·예약금 방식 가능 여부. 근거: docs/api/reservation.md 1.5 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ReservationPaymentRule {

    /** 첫 입금 기한의 날짜 */
    static LocalDate depositDueDate(LocalDate requestedDate, LocalDate departureDate, int unpaidReleaseDays) {
        LocalDate byRelease = requestedDate.plusDays(unpaidReleaseDays);
        LocalDate byDeparture = departureDate.minusDays(1);
        LocalDate due = byRelease.isBefore(byDeparture) ? byRelease : byDeparture;
        return due.isBefore(requestedDate) ? requestedDate : due;

    }

    /** 잔금 기한의 날짜 */
    static LocalDate balanceDueDate(LocalDate departureDate, int balanceDueDays) {
        return departureDate.minusDays(balanceDueDays);
    }

    /** 잔금 기한이 첫 입금 기한보다 늦어야(같은 날은 안 됨) 예약금 방식을 고를 수 있다 */
    static boolean canPayByDeposit(LocalDate today, LocalDate departureDate, int balanceDueDays, int unpaidReleaseDays) {
        return balanceDueDate(departureDate, balanceDueDays)
                .isAfter(depositDueDate(today, departureDate, unpaidReleaseDays));

    }
    
}
