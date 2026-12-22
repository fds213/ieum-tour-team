package com.ieumtour.reservation.service;

import com.ieumtour.reservation.service.CardPaymentGateway.Cancellation;
import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.FailureType;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.ieumtour.reservation.service.CardPaymentGateway.Result;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

final class TossPaymentResponse {
    private static final Set<String> REJECTED = Set.of("INVALID_PAYMENT_KEY", "NOT_FOUND_PAYMENT",
            "NOT_FOUND_PAYMENT_SESSION", "INVALID_REQUEST", "FORBIDDEN_REQUEST",
            "REJECT_CARD_COMPANY", "INVALID_REJECT_CARD",
            "REJECT_CARD_PAYMENT", "INVALID_CARD_EXPIRATION", "INVALID_STOPPED_CARD", "INVALID_CARD_LOST_OR_STOLEN",
            "INVALID_CARD_NUMBER", "INVALID_CARD_INSTALLMENT_PLAN", "EXCEED_MAX_CARD_INSTALLMENT_PLAN",
            "NOT_SUPPORTED_INSTALLMENT_PLAN_CARD_OR_MERCHANT", "NOT_SUPPORTED_MONTHLY_INSTALLMENT_PLAN",
            "NOT_ALLOWED_POINT_USE", "BELOW_MINIMUM_AMOUNT", "EXCEED_MAX_DAILY_PAYMENT_COUNT",
            "EXCEED_MAX_PAYMENT_AMOUNT", "EXCEED_MAX_AMOUNT", "EXCEED_MAX_MONTHLY_PAYMENT_AMOUNT",
            "EXCEED_MAX_ONE_DAY_AMOUNT", "EXCEED_MAX_AUTH_COUNT", "INVALID_PASSWORD", "FDS_ERROR");

    /** 조회에서 404와 코드가 함께 맞아야 담당자가 거래 없음으로 끝낼 수 있다. */
    static Result readLookup(int httpStatus, JsonNode data) {
        var result = read(httpStatus, data, false);
        if (httpStatus != 404 && result instanceof Failure failure && "NOT_FOUND_PAYMENT".equals(failure.code())) {
            return new Failure(FailureType.CHECK_REQUIRED, null);
        }
        return result;
    }

    /** 승인 거절만 바로 실패다. 조회·취소 오류로는 주문을 끝내지 않는다. */
    static Result read(int httpStatus, JsonNode data, boolean confirm) {
        if (httpStatus != 200) {
            String code = text(data, "code");
            boolean rejected = confirm && httpStatus >= 400 && httpStatus < 500 && httpStatus != 401
                    && REJECTED.contains(code) && data.path("message").isString();
            return new Failure(rejected ? FailureType.FAILED : FailureType.CHECK_REQUIRED, code);
        }

        String status = text(data, "status");
        String method = data.required("method").isNull() ? null : text(data, "method");
        Instant approvedAt = data.required("approvedAt").isNull() ? null : Instant.parse(text(data, "approvedAt"));
        JsonNode easyPay = data.path("easyPay");
        boolean hasEasyPay = !easyPay.isMissingNode() && !easyPay.isNull();
        if ((hasEasyPay && !easyPay.isObject()) || !data.path("isPartialCancelable").isBoolean()
                || ("DONE".equals(status) && (method == null || approvedAt == null))) {
            throw new IllegalArgumentException();
        }
        return new Payment(text(data, "orderId"), text(data, "paymentKey"), text(data, "currency"),
                amount(data, "totalAmount"), amount(data, "balanceAmount"), method, hasEasyPay, status, approvedAt,
                data.get("isPartialCancelable").booleanValue(), cancellations(data.path("cancels")));
    }

    /** 순서에 기대지 않고 요청번호와 금액을 대조할 수 있게 모든 취소 건을 돌려준다. */
    private static List<Cancellation> cancellations(JsonNode cancels) {
        if (cancels.isNull() || cancels.isMissingNode()) {
            return List.of();
        }
        if (!cancels.isArray()) {
            throw new IllegalArgumentException();
        }
        var result = new ArrayList<Cancellation>();
        for (JsonNode item : cancels) {
            result.add(new Cancellation(text(item, "transactionKey"), text(item, "cancelReason"),
                    amount(item, "cancelAmount"), text(item, "cancelStatus"), Instant.parse(text(item, "canceledAt"))));
        }
        return List.copyOf(result);
    }

    /** 숫자나 빈 값을 식별값으로 바꿔 읽지 않는다. */
    private static String text(JsonNode data, String name) {
        JsonNode field = data.path(name);
        if (!field.isString() || field.stringValue().isBlank()) {
            throw new IllegalArgumentException();
        }
        return field.stringValue();
    }

    /** 누락이나 소수점 이하 금액이 0원으로 읽히지 않게 한다. */
    private static long amount(JsonNode data, String name) {
        JsonNode field = data.path(name);
        if (!field.isIntegralNumber() || !field.canConvertToLong() || field.longValue() < 0) {
            throw new IllegalArgumentException();
        }
        return field.longValue();
    }
}
