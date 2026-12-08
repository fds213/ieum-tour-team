package com.ieumtour.reservation.service;

import static org.springframework.http.HttpStatus.CONFLICT;

import com.ieumtour.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;

@AllArgsConstructor
public enum ReservationErrorCode implements ErrorCode {
    RESERVATION_PRICE_CHANGED(CONFLICT, "금액이 변경되었습니다."),
    RESERVATION_INVALID_STATUS(CONFLICT, "현재 예약 상태에서 이 작업을 할 수 없습니다.");

    private final HttpStatus status;
    private final String message;

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }
}
