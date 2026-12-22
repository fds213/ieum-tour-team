package com.ieumtour.reservation.service;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;

import com.ieumtour.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;

@AllArgsConstructor
public enum ReservationErrorCode implements ErrorCode {
    RESERVATION_LOOKUP_FAILED(HttpStatus.NOT_FOUND, "예약번호와 휴대폰번호를 다시 확인해 주세요."),
    RESERVATION_LOOKUP_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "잠시 뒤에 다시 시도해 주세요."),
    RESERVATION_PRICE_CHANGED(CONFLICT, "금액이 변경되었습니다."),
    RESERVATION_INVALID_STATUS(CONFLICT, "현재 예약 상태에서 이 작업을 할 수 없습니다."),
    RESERVATION_REFUND_REQUIRED(CONFLICT, "받은 돈이 있어 환불 처리가 필요합니다."),
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."),
    CARD_PAYMENT_NOT_PAYABLE(CONFLICT, "지금은 카드로 결제할 수 없습니다. 예약 상세를 다시 확인해 주세요."),
    CARD_PAYMENT_IN_PROGRESS(CONFLICT, "카드 승인 결과를 확인하고 있습니다."),
    CARD_PAYMENT_UNAVAILABLE(CONFLICT, "카드 결제를 잠시 중단했습니다. 담당자에게 문의해 주세요."),
    CARD_PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "카드 결제 주문을 찾을 수 없습니다."),
    CARD_PAYMENT_EXPIRED(CONFLICT, "결제할 수 있는 시간이 지났습니다. 예약 상세를 다시 확인해 주세요."),
    CARD_PAYMENT_CONFLICT(CONFLICT, "주문과 결제 정보가 다릅니다. 예약 상세를 다시 확인해 주세요."),
    PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "입금 기록을 찾을 수 없습니다."),
    PAYMENT_NOT_EDITABLE(CONFLICT, "현재 예약의 입금을 등록하거나 정정할 수 없습니다."),
    PAYMENT_REQUEST_CONFLICT(CONFLICT, "같은 요청 키로 등록한 입금 내용이 다릅니다."),
    PAYMENT_ALREADY_VOIDED(CONFLICT, "이미 정정된 입금입니다."),
    REFUND_NOT_FOUND(HttpStatus.NOT_FOUND, "환불 기록을 찾을 수 없습니다."),
    REFUND_AMOUNT_CHANGED(CONFLICT, "받은 돈이 달라졌습니다. 예약을 다시 확인해 주세요."),
    CARD_PARTIAL_CANCEL_UNAVAILABLE(CONFLICT, "카드 결제를 부분취소할 수 없습니다. 수수료를 다시 확인해 주세요."),
    REFUND_INVALID_STATUS(CONFLICT, "이미 처리된 환불입니다."),
    REFUND_METHOD_MISMATCH(CONFLICT, "예약의 결제 수단에 맞는 환불 방법을 선택해 주세요."),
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
