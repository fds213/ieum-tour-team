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
    @DisplayName("설정을 생략해도 시험 키가 맞으면 결제창에 쓸 키는 있지만 신규 신청은 무통장만 받는다")
    void disabledByDefault() {
        var env = new MockEnvironment()
                .withProperty("TOSS_TEST_CLIENT_KEY", "test_ck_fake")
                .withProperty("TOSS_TEST_SECRET_KEY", "test_sk_fake");
        var gateway = new TossCardPaymentGateway(env);
        assertThat(gateway.isAvailable()).isTrue();
        var methods = new ReservationPaymentMethods(env, gateway);
        assertThat(methods.offered()).containsExactly(BANK_TRANSFER);
        assertThat(methods.clientKey()).isNotNull();
        methods.check(BANK_TRANSFER, PaymentPlan.FULL, new ReservationPriceResult(0, 0, Map.of()), true);
    }

    @ParameterizedTest(name = "{index}번째 설정")
    @CsvSource({"'',test_sk_fake", "test_ck_fake,''", "test_sk_fake,test_ck_fake", "wrong,test_sk_fake",
            "test_ck_fake,wrong", "test_ck,test_sk", "test_ck_fake,test_sk_fake:",
            "test_ck_fake,test_sk_fake\u200B", "test_ck_fake,test_sk_fake\u0001x",
            "test_ck_fake:,test_sk_fake", "test_ck_fake,test_sk_\u00A0fake", "'test_ck fake',test_sk_fake"})
    @DisplayName("카드 설정을 켜도 시험 키가 잘못되면 신청할 수 없고 결제창에 쓸 키가 없다")
    void invalidKeys(String client, String secret) {
        var env = new MockEnvironment()
                .withProperty("CARD_PAYMENT_ENABLED", "true")
                .withProperty("TOSS_TEST_CLIENT_KEY", client)
                .withProperty("TOSS_TEST_SECRET_KEY", secret);
        var gateway = new TossCardPaymentGateway(env);
        assertThat(gateway.isAvailable()).isFalse();
        var methods = new ReservationPaymentMethods(env, gateway);
        assertThat(methods.offered()).doesNotContain(CARD);
        assertThat(methods.clientKey() == null).isTrue();
    }
}
