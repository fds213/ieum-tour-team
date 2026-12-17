package com.ieumtour.reservation.service;

import com.ieumtour.common.util.KoreaTime;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 신청서 조회와 실제 신청에 쓰는 입금 기한과 결제 방식(예약 명세 1.5). */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ReservationPaymentRule {

    /** 신청 시각부터 하루를 24시간으로 세고, 출발 전날을 넘기지 않는다. */
    static Instant depositDueAt(Instant requestedAt, LocalDate departureDate, int unpaidReleaseDays) {
        LocalDate today = requestedAt.atZone(KoreaTime.ZONE).toLocalDate();
        if (unpaidReleaseDays == 0 || !departureDate.isAfter(today)) {
            return endOfDay(today);
        }
        Instant due = requestedAt.truncatedTo(ChronoUnit.SECONDS).plus(unpaidReleaseDays, ChronoUnit.DAYS);
        Instant limit = endOfDay(departureDate.minusDays(1));
        return due.isBefore(limit) ? due : limit;
    }

    /** 잔금은 출발 N일 전 한국 시각 23:59:59까지 받는다. */
    static Instant balanceDueAt(LocalDate departureDate, int balanceDueDays) {
        return endOfDay(departureDate.minusDays(balanceDueDays));
    }

    /** 같은 날이어도 잔금 기한이 첫 입금 기한보다 늦으면 나눠 낼 수 있다. */
    static boolean canPayByDeposit(Instant requestedAt, LocalDate departureDate, int balanceDueDays, int unpaidReleaseDays) {
        return balanceDueAt(departureDate, balanceDueDays)
                .isAfter(depositDueAt(requestedAt, departureDate, unpaidReleaseDays));
    }

    /** 한국 날짜의 마지막 초를 돌려준다. */
    private static Instant endOfDay(LocalDate date) {
        return date.atTime(23, 59, 59).atZone(KoreaTime.ZONE).toInstant();
    }
}
