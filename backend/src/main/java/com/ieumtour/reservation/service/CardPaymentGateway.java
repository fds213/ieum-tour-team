package com.ieumtour.reservation.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 업체 호출은 트랜잭션 밖에서 한다. 입금과 취소 완료 여부는 호출한 쪽에서 주문과 대조해 정한다. */
interface CardPaymentGateway {

    /** 시험용 키와 통신 설정으로 요청을 보낼 수 있는지 확인한다. */
    boolean isAvailable();

    /** 저장한 주문번호와 금액으로 승인을 한 번 요청한다. */
    Result confirm(String paymentKey, String orderId, long amount, UUID requestId);

    /** 승인을 요청한 결제의 현재 상태와 취소 내역을 조회한다. */
    Result lookup(String paymentKey);

    /** 요청번호를 취소 사유로 남기고 지정 금액만큼 취소한다. */
    Result cancel(String paymentKey, long amount, UUID requestId, UUID retryKey);

    /** 입금과 맞지 않는 승인은 금액을 지정하지 않고 잔액 전부를 취소한다. */
    Result cancelRemaining(String paymentKey, UUID requestId, UUID retryKey);

    sealed interface Result permits Payment, Failure {}

    record Payment(String orderId, String paymentKey, String currency, long totalAmount, long balanceAmount,
            String method, boolean easyPay, String status, Instant approvedAt,
            boolean partialCancelable, List<Cancellation> cancels) implements Result {

        /** 업체 식별값을 로그에 남기지 않는다. */
        @Override
        public String toString() { return "Payment"; }
    }

    record Cancellation(String transactionKey, String cancelReason, long cancelAmount,
            String cancelStatus, Instant canceledAt) {

        /** 취소 거래번호와 사유를 가린다. */
        @Override
        public String toString() { return "Cancellation"; }
    }

    enum FailureType { FAILED, CHECK_REQUIRED }

    /** 업체 코드를 받지 못하면 code는 null이다. */
    record Failure(FailureType type, String code) implements Result {

        /** 업체가 보낸 문자열은 출력하지 않는다. */
        @Override
        public String toString() { return "Failure[type=" + type + "]"; }
    }
}
