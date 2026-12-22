package com.ieumtour.reservation.service;

import java.util.UUID;

/** 각 시험이 지정한 응답만 사용한다. */
record FakeCardPaymentGateway(boolean isAvailable, Result confirmation, Result lookup, Result cancellation)
        implements CardPaymentGateway {

    /** 승인 결과를 돌려준다. */
    @Override
    public Result confirm(String paymentKey, String orderId, long amount, UUID requestId) {
        return confirmation;
    }

    /** 재조회 결과를 돌려준다. */
    @Override
    public Result lookup(String paymentKey) { return lookup; }

    /** 잔액 전부를 취소한 결과를 돌려준다. */
    @Override
    public Result cancelRemaining(String paymentKey, UUID requestId, UUID retryKey) { return cancellation; }

    /** 취소 결과를 돌려준다. */
    @Override
    public Result cancel(String paymentKey, long amount, UUID requestId, UUID retryKey) { return cancellation; }
}
