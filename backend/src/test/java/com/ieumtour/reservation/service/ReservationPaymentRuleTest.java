package com.ieumtour.reservation.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReservationPaymentRuleTest {

    private static final LocalDate DEPARTURE = LocalDate.of(2026, 12, 24);

    @ParameterizedTest
    @CsvSource({
            "01T15:01:02.987, 2, 03T15:01:02",
            "01T00:00:00,     0, 01T23:59:59",
            "22T15:00:00,     2, 23T23:59:59",
            "24T06:00:00,     2, 24T23:59:59"
    })
    @DisplayName("첫 입금은 기본 48시간 안에 받되 출발 전날 상한과 0일·당일 출발 예외를 지킨다")
    void depositDeadline(String requested, int days, String expected) {
        assertThat(ReservationPaymentRule.depositDueAt(koreaTime(requested), DEPARTURE, days))
                .isEqualTo(koreaTime(expected));
    }

    @ParameterizedTest
    @CsvSource({
            "01T15:00:00, 7,  17T23:59:59, true",
            "10T23:59:58, 12, 12T23:59:59, true",
            "10T23:59:59, 12, 12T23:59:59, false",
            "10T23:59:59, 11, 13T23:59:59, true",
            "22T15:00:00, 7,  17T23:59:59, false"
    })
    @DisplayName("잔금 기한이 첫 마감보다 1초라도 늦어야 나눠 낼 수 있다")
    void canPayByDeposit(String requested, int days, String balance, boolean available) {
        assertThat(ReservationPaymentRule.balanceDueAt(DEPARTURE, days)).isEqualTo(koreaTime(balance));
        assertThat(ReservationPaymentRule.canPayByDeposit(koreaTime(requested), DEPARTURE, days, 2))
                .isEqualTo(available);
    }

    /** 2026년 12월 한국 시각을 마감 비교에 쓸 시점으로 바꾼다. */
    private Instant koreaTime(String dayAndTime) {
        return OffsetDateTime.parse("2026-12-" + dayAndTime + "+09:00").toInstant();
    }
}
