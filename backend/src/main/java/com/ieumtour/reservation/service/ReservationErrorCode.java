package com.ieumtour.reservation.service;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;

import com.ieumtour.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;

@AllArgsConstructor
public enum ReservationErrorCode implements ErrorCode {
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."),
    RESERVATION_LOOKUP_FAILED(HttpStatus.NOT_FOUND, "예약번호와 휴대폰번호를 다시 확인해 주세요."),
    RESERVATION_LOOKUP_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "잠시 뒤에 다시 시도해 주세요."),
    RESERVATION_PRICE_CHANGED(CONFLICT, "금액이 변경되었습니다."),
    RESERVATION_INVALID_STATUS(CONFLICT, "현재 예약 상태에서 이 작업을 할 수 없습니다."),
    RESERVATION_ACCESS_DENIED(FORBIDDEN, "조회 확인이 끝났습니다. 다시 확인해 주세요.");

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
