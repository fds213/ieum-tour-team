package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.PaymentMethod.BANK_TRANSFER;
import static com.ieumtour.reservation.entity.PaymentMethod.CARD;
import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.reservation.dto.ReservationPriceResult;
import com.ieumtour.reservation.entity.PaymentPlan;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

class ReservationPaymentMethodsTest {
    @Test
    @DisplayName("시험 키가 맞으면 결제창에 쓸 키는 있지만 신규 신청은 무통장만 받는다")
    void disabledByDefault() {
        var methods = new ReservationPaymentMethods(new MockEnvironment()
                .withProperty("TOSS_TEST_CLIENT_KEY", "test_ck_fake")
                .withProperty("TOSS_TEST_SECRET_KEY", "test_sk_fake"));
        assertThat(methods.offered()).containsExactly(BANK_TRANSFER);
        assertThat(methods.clientKey()).isNotNull();
        methods.check(BANK_TRANSFER, PaymentPlan.FULL, new ReservationPriceResult(0, 0, Map.of()), true);
    }

    @ParameterizedTest
    @CsvSource({"'',test_sk_fake", "test_ck_fake,''", "test_sk_fake,test_ck_fake", "wrong,test_sk_fake",
            "test_ck_fake,wrong", "test_ck,test_sk", "'test_ck fake',test_sk_fake"})
    @DisplayName("카드 설정을 넣어도 신규 카드 신청은 막고 시험 키가 잘못되면 결제창에 쓸 키가 없다")
    void invalidKeys(String client, String secret) {
        var methods = new ReservationPaymentMethods(new MockEnvironment()
                .withProperty("CARD_PAYMENT_ENABLED", "true")
                .withProperty("TOSS_TEST_CLIENT_KEY", client)
                .withProperty("TOSS_TEST_SECRET_KEY", secret));
        assertThat(methods.offered()).doesNotContain(CARD);
        assertThat(methods.clientKey()).isNull();
    }
}
