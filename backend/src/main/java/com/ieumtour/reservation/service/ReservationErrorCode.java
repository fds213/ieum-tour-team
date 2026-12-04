package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ReservationErrorCode implements ErrorCode {
    RESERVATION_INVALID_STATUS;

    /** 상태 충돌의 HTTP 상태 코드. */
    @Override
    public HttpStatus status() {
        return HttpStatus.CONFLICT;
    }

    /** API 명세의 오류 코드. */
    @Override
    public String code() {
        return name();
    }

    /** 사용자에게 보여 줄 상태 오류 메시지. */
    @Override
    public String message() {
        return "현재 예약 상태에서 이 작업을 할 수 없습니다.";
    }
}
