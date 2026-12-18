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
    private final List<PaymentMethod> offered;

    /** 신규 신청 설정과 기존 카드 예약의 결제 가능 여부를 구분한다. 비밀 키는 보관하지 않는다. */
    ReservationPaymentMethods(Environment env) {
        String client = env.getProperty("TOSS_TEST_CLIENT_KEY", "");
        String secret = env.getProperty("TOSS_TEST_SECRET_KEY", "");
        clientKey = client.matches("test_ck\\S+") && secret.matches("test_sk\\S+") ? client : null;
        offered = clientKey != null && "true".equalsIgnoreCase(env.getProperty("CARD_PAYMENT_ENABLED"))
                ? List.of(PaymentMethod.BANK_TRANSFER, PaymentMethod.CARD) : List.of(PaymentMethod.BANK_TRANSFER);
    }

    /** 신청서에 보여 줄 수단이다. */
    List<PaymentMethod> offered() {
        return offered;
    }

    /** 기존 예약의 결제창은 신규 신청을 꺼도 시험용 키 두 개가 있으면 열 수 있다. */
    String clientKey() {
        return clientKey;
    }

    /** 1인실 등 추가 금액까지 반영된 서버 계산값에서 한 번에 낼 돈마다 최솟값을 본다. */
    void check(PaymentMethod method, PaymentPlan plan, ReservationPriceResult price, boolean receipt) {
        if (method == PaymentMethod.BANK_TRANSFER) {
            return;
        }
        if (!offered.contains(method)) {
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
