package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.dto.ReservationPriceResult;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentPlan;
import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
class ReservationPaymentMethods {
    static final long MIN_CARD_AMOUNT = 100;
    private final String clientKey;

    /** 기존 카드 예약에 쓸 시험용 키를 확인한다. 비밀 키는 보관하지 않는다. */
    ReservationPaymentMethods(Environment env) {
        String client = env.getProperty("TOSS_TEST_CLIENT_KEY", "");
        String secret = env.getProperty("TOSS_TEST_SECRET_KEY", "");
        clientKey = client.matches("test_ck\\S+") && secret.matches("test_sk\\S+") ? client : null;
    }

    /** 승인·취소, 관리자 수단 검사와 화면 보호가 갖춰질 때까지 무통장만 받는다. */
    List<PaymentMethod> offered() { return List.of(PaymentMethod.BANK_TRANSFER); }

    /** 두 키의 형식이 맞아야 결제창에 쓸 키를 돌려준다. */
    String clientKey() { return clientKey; }

    /** 1인실 등 추가 금액까지 반영된 서버 계산값에서 한 번에 낼 돈마다 최솟값을 본다. */
    void check(PaymentMethod method, PaymentPlan plan, ReservationPriceResult price, boolean receipt) {
        if (method == PaymentMethod.BANK_TRANSFER) {
            return;
        }
        if (!offered().contains(method)) {
            throw BusinessException.invalidField("paymentMethod", "지금은 카드 결제를 신청할 수 없습니다.");
        }
        if (receipt) {
            throw BusinessException.invalidField("cashReceiptRequested", "카드 결제에는 현금영수증을 신청할 수 없습니다.");
        }
        long first = plan == PaymentPlan.FULL ? price.totalAmount() : price.depositAmount();
        if (first < MIN_CARD_AMOUNT || (plan == PaymentPlan.DEPOSIT && price.totalAmount() - first < MIN_CARD_AMOUNT)) {
            throw BusinessException.invalidField("paymentMethod", "카드로 한 번에 결제할 금액은 100원 이상이어야 합니다.");
        }
    }
}
