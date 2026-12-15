package com.ieumtour.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory.Actor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReservationStatusPolicyTest {

    @ParameterizedTest
    @CsvSource({
        "ADMIN, REQUESTED, CONFIRMED,",
        "ADMIN, REQUESTED, REJECTED,",
        "ADMIN, REQUESTED, CANCELLED,",
        "CUSTOMER, REQUESTED, CANCEL_REQUESTED,",
        "CUSTOMER, CONFIRMED, CANCEL_REQUESTED,",
        "ADMIN, CONFIRMED, CANCELLED,",
        "ADMIN, CONFIRMED, COMPLETED,",
        "ADMIN, COMPLETED, CONFIRMED,",
        "ADMIN, CANCEL_REQUESTED, CANCELLED,",
        "ADMIN, CANCEL_REQUESTED, REQUESTED, REQUESTED",
        "ADMIN, CANCEL_REQUESTED, CONFIRMED, CONFIRMED"
    })
    @DisplayName("업무 흐름의 상태 전이와 취소요청 철회를 허용한다")
    void allowed(Actor actor, ReservationStatus current, ReservationStatus target, ReservationStatus previous) {
        ReservationStatusPolicy.requireAllowed(current, target, actor, previous);
    }

    @ParameterizedTest
    @CsvSource({
        "CUSTOMER, REQUESTED, CONFIRMED,",
        "CUSTOMER, CONFIRMED, CANCELLED,",
        "CUSTOMER, CANCEL_REQUESTED, REQUESTED, REQUESTED",
        "CUSTOMER, CANCEL_REQUESTED, CANCEL_REQUESTED,",
        "CUSTOMER, CANCELLED, CANCEL_REQUESTED,",
        "CUSTOMER, REJECTED, CANCEL_REQUESTED,",
        "CUSTOMER, COMPLETED, CANCEL_REQUESTED,",
        "CUSTOMER, COMPLETED, CONFIRMED,",
        "SYSTEM, COMPLETED, CONFIRMED,",
        "ADMIN, REQUESTED, CANCEL_REQUESTED,",
        "ADMIN, CONFIRMED, CANCEL_REQUESTED,",
        "ADMIN, CONFIRMED, REQUESTED,",
        "ADMIN, REQUESTED, COMPLETED,",
        "ADMIN, REQUESTED, REQUESTED,",
        "ADMIN, CONFIRMED, REJECTED,",
        "ADMIN, CANCEL_REQUESTED, CONFIRMED, REQUESTED",
        "ADMIN, CANCEL_REQUESTED, REQUESTED, CONFIRMED",
        "ADMIN, CANCEL_REQUESTED, REJECTED, REJECTED",
        "ADMIN, CANCEL_REQUESTED, CANCEL_REQUESTED, CANCEL_REQUESTED",
        "ADMIN, CANCEL_REQUESTED, REQUESTED,",
        "ADMIN, CANCELLED, CONFIRMED,",
        "ADMIN, REJECTED, REQUESTED,",
        "ADMIN, COMPLETED, CANCELLED,",
        "SYSTEM, REQUESTED, CANCELLED,",
        ", REQUESTED, CONFIRMED,",
        "ADMIN, , CONFIRMED,",
        "ADMIN, REQUESTED, ,",
        "CUSTOMER, , CANCEL_REQUESTED,",
        "CUSTOMER, CONFIRMED, ,"
    })
    @DisplayName("권한, 순서 또는 철회 전 상태가 잘못된 전이는 상태 충돌로 거절한다")
    void rejected(Actor actor, ReservationStatus current, ReservationStatus target, ReservationStatus previous) {
        assertThatThrownBy(() -> ReservationStatusPolicy.requireAllowed(current, target, actor, previous))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getErrorCode())
                                .isEqualTo(ReservationErrorCode.RESERVATION_INVALID_STATUS));
    }
}
