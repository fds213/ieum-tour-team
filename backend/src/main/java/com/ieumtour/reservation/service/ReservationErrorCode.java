package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;

import static org.springframework.http.HttpStatus.*;

@AllArgsConstructor
public enum ReservationErrorCode implements ErrorCode {
    RESERVATION_PRICE_CHANGED(CONFLICT, "금액이 변경되었습니다.");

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
