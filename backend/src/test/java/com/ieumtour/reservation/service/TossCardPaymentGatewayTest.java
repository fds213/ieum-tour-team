package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.service.CardPaymentGateway.FailureType.CHECK_REQUIRED;
import static com.ieumtour.reservation.service.CardPaymentGateway.FailureType.FAILED;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.ieumtour.reservation.service.CardPaymentGateway.Cancellation;
import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class TossCardPaymentGatewayTest {
    private static final JsonMapper JSON = new JsonMapper();
    private static final String CLIENT = "test_ck_dummy", SECRET = "test_sk_dummy";
    private static final String KEY = "dummy/key?x";
    private static final String BASIC = "Basic " + Base64.getEncoder().encodeToString((SECRET + ":").getBytes(UTF_8));
    private static final String PAYMENT = """
            {"paymentKey":"returned","orderId":"other","currency":"KRW","totalAmount":30000,"balanceAmount":30000,
             "method":"카드","easyPay":null,"status":"DONE","approvedAt":"2026-12-01T10:00:00+09:00",
             "isPartialCancelable":true,"cancels":null,"futureField":"response-marker"}
            """;
    private final UUID id = UUID.randomUUID();
    private final UUID retryKey = UUID.randomUUID();
    private final AtomicInteger calls = new AtomicInteger();
    private final CountDownLatch release = new CountDownLatch(1);
    private HttpServer server;
    private String origin;
    private CardPaymentGateway gateway;
    private volatile int status = 200;
    private volatile String response = PAYMENT;
    private volatile String target, body;
    private volatile Headers headers;

    /** 매번 이 컴퓨터에서만 접근 가능한 임시 포트로 보낸다. */
    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::respond);
        server.start();
        origin = "http://127.0.0.1:" + server.getAddress().getPort();
        gateway = new TossCardPaymentGateway(CLIENT, SECRET, origin, Duration.ofSeconds(2));
    }

    /** 지연 중인 응답을 풀고 서버를 닫는다. */
    @AfterEach
    void stop() {
        release.countDown();
        server.stop(0);
    }

    /** 수신 횟수와 요청을 기록하고, 응답 없이 연결을 끊거나 본문을 늦출 수도 있다. */
    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            calls.incrementAndGet();
            target = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            headers = exchange.getRequestHeaders();
            body = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
            if (response == null) return;
            byte[] bytes = response.getBytes(UTF_8);
            if (status == 307) exchange.getResponseHeaders().add("Location", "/elsewhere");
            exchange.sendResponseHeaders(status, bytes.length);
            if (response.isEmpty()) release.await(5, TimeUnit.SECONDS);
            exchange.getResponseBody().write(bytes);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("승인은 주문과 금액만 식별값과 보내고, 추가 필드는 무시하며 응답의 값을 그대로 돌려준다")
    void confirm(CapturedOutput output) {
        var result = gateway.confirm(KEY, "ordered", 70000, id);
        assertThat(target).isEqualTo("POST /v1/payments/confirm");
        assertThat(headers.getFirst("Authorization")).isEqualTo(BASIC);
        assertThat(headers.getFirst("Idempotency-Key")).isEqualTo(id.toString());
        assertThat(headers.getFirst("Content-Type")).isEqualTo("application/json");
        assertThat(JSON.readTree(body)).isEqualTo(JSON.readTree("""
                {"paymentKey":"dummy/key?x","orderId":"ordered","amount":70000}"""));
        assertThat(result).isEqualTo(new Payment("other", "returned", "KRW", 30000, 30000, "카드", false,
                "DONE", Instant.parse("2026-12-01T01:00:00Z"), true, List.of()));
        assertThat(output.getAll() + gateway + result).doesNotContain(KEY, "returned", "ordered", CLIENT,
                SECRET, BASIC, "response-marker", id.toString());
    }

    @Test
    @DisplayName("조회와 일부 취소에서 간편결제와 취소 내역을 읽고 사유에는 요청번호만 보낸다")
    void cancel(CapturedOutput output) {
        response = PAYMENT.replace("30000,\n", "10000,\n").replace("DONE", "PARTIAL_CANCELED")
                .replace("Pay\":null", "Pay\":{}").replace("cancels\":null", """
                        cancels":[{"cancelReason":"%s","cancelAmount":20000,"cancelStatus":"DONE",
                        "transactionKey":"tx-marker","canceledAt":"2026-12-02T10:00:00+09:00"}]""".formatted(id));
        var result = (Payment) gateway.lookup(KEY);
        assertThat(target).isEqualTo("GET /v1/payments/dummy%2Fkey%3Fx");
        assertThat(headers.getFirst("Authorization")).isEqualTo(BASIC);
        assertThat(headers.getFirst("Idempotency-Key")).isNull();
        assertThat(body).isEmpty();
        assertThat(result.balanceAmount()).isEqualTo(10000);
        assertThat(result.easyPay()).isTrue();
        assertThat(result.cancels()).containsExactly(new Cancellation("tx-marker", id.toString(), 20000,
                "DONE", Instant.parse("2026-12-02T01:00:00Z")));
        assertThat(gateway.cancel(KEY, 20000, id, retryKey)).isEqualTo(result);
        assertThat(target).isEqualTo("POST /v1/payments/dummy%2Fkey%3Fx/cancel");
        assertThat(headers.getFirst("Authorization")).isEqualTo(BASIC);
        assertThat(headers.getFirst("Idempotency-Key")).isEqualTo(retryKey.toString());
        assertThat(JSON.readTree(body)).isEqualTo(JSON.readTree("""
                {"cancelAmount":20000,"cancelReason":"%s"}""".formatted(id)));
        assertThat(output.getAll() + result + result.cancels()).doesNotContain("tx-marker", KEY, "dummy%2Fkey",
                SECRET, CLIENT, BASIC, id.toString(), "response-marker");
    }

    @Test
    @DisplayName("잔액 전체 취소도 응답이 끊기면 확인이 필요하고 재시도 키와 사유는 따로 보낸다")
    void remainingDisconnected() {
        response = null;
        assertThat(gateway.cancelRemaining(KEY, id, retryKey)).isEqualTo(new Failure(CHECK_REQUIRED, null));
        assertThat(calls.get()).isOne();
        assertThat(target).endsWith("/cancel");
        assertThat(headers.getFirst("Idempotency-Key")).isEqualTo(retryKey.toString());
        assertThat(JSON.readTree(body)).isEqualTo(JSON.readTree("{\"cancelReason\":\"" + id + "\"}"));
    }

    @Test
    @DisplayName("잔액 전부 취소는 금액 없이 보내고, 남은 금액 0원 CANCELED 응답을 읽으며 값을 출력하지 않는다")
    void cancelRemaining(CapturedOutput output) {
        response = PAYMENT.replace("\"balanceAmount\":30000", "\"balanceAmount\":0").replace("DONE", "CANCELED")
                .replace("cancels\":null", """
                        cancels":[{"cancelReason":"%s","cancelAmount":30000,"cancelStatus":"DONE",
                        "transactionKey":"tx-marker","canceledAt":"2026-12-02T10:00:00+09:00"}]""".formatted(id));
        var result = (Payment) gateway.cancelRemaining(KEY, id, retryKey);
        assertThat(target).isEqualTo("POST /v1/payments/dummy%2Fkey%3Fx/cancel");
        assertThat(headers.getFirst("Authorization")).isEqualTo(BASIC);
        assertThat(headers.getFirst("Idempotency-Key")).isEqualTo(retryKey.toString());
        assertThat(JSON.readTree(body)).isEqualTo(JSON.readTree("{\"cancelReason\":\"" + id + "\"}"));
        assertThat(result.status()).isEqualTo("CANCELED");
        assertThat(result.balanceAmount()).isZero();
        assertThat(result.cancels()).singleElement().extracting(Cancellation::cancelAmount).isEqualTo(30000L);
        assertThat(gateway.cancelRemaining(KEY, id, retryKey)).isEqualTo(result);
        assertThat(JSON.readTree(body)).isEqualTo(JSON.readTree("{\"cancelReason\":\"" + id + "\"}"));
        assertThat(calls.get()).isEqualTo(2);
        assertThat(output.getAll() + result + result.cancels()).doesNotContain("tx-marker", KEY, "dummy%2Fkey",
                SECRET, CLIENT, BASIC, id.toString(), "response-marker");
    }

    @ParameterizedTest
    @CsvSource({"400,INVALID_PAYMENT_KEY", "404,NOT_FOUND_PAYMENT", "404,NOT_FOUND_PAYMENT_SESSION",
            "400,INVALID_REQUEST", "403,FORBIDDEN_REQUEST", "403,REJECT_CARD_COMPANY", "400,INVALID_REJECT_CARD",
            "400,REJECT_CARD_PAYMENT", "400,INVALID_CARD_EXPIRATION", "400,INVALID_STOPPED_CARD",
            "400,INVALID_CARD_LOST_OR_STOLEN", "400,INVALID_CARD_NUMBER", "400,INVALID_CARD_INSTALLMENT_PLAN",
            "400,EXCEED_MAX_CARD_INSTALLMENT_PLAN", "400,NOT_SUPPORTED_INSTALLMENT_PLAN_CARD_OR_MERCHANT",
            "400,NOT_SUPPORTED_MONTHLY_INSTALLMENT_PLAN", "400,NOT_ALLOWED_POINT_USE", "400,BELOW_MINIMUM_AMOUNT",
            "400,EXCEED_MAX_DAILY_PAYMENT_COUNT", "400,EXCEED_MAX_PAYMENT_AMOUNT", "400,EXCEED_MAX_AMOUNT",
            "400,EXCEED_MAX_MONTHLY_PAYMENT_AMOUNT", "400,EXCEED_MAX_ONE_DAY_AMOUNT", "400,EXCEED_MAX_AUTH_COUNT",
            "400,INVALID_PASSWORD", "400,FDS_ERROR"})
    @DisplayName("승인 거절 코드는 조회에서 확인이 필요하고 취소는 별도 목록을 따른다")
    void rejected(int http, String code, CapturedOutput output) {
        status = http;
        response = "{\"code\":\"" + code + "\",\"message\":\"error-marker\"}";
        assertThat(gateway.confirm(KEY, "ordered", 30000, id)).isEqualTo(new Failure(FAILED, code));
        assertThat(gateway.lookup(KEY)).isEqualTo(new Failure(CHECK_REQUIRED, code));
        var type = List.of("NOT_FOUND_PAYMENT", "INVALID_REQUEST", "FORBIDDEN_REQUEST").contains(code)
                ? FAILED : CHECK_REQUIRED;
        assertThat(gateway.cancel(KEY, 30000, id, retryKey)).isEqualTo(new Failure(type, code));
        assertThat(output.getAll()).doesNotContain("error-marker", KEY, "dummy%2Fkey", SECRET, BASIC);
    }

    @Test
    @DisplayName("같은 요청번호와 마이크로초는 같은 키이고 둘 중 하나라도 바뀌면 새 키다")
    void key() {
        var time = Instant.parse("2026-12-01T01:00:00.123456789Z");
        assertThat(CardCancellationKey.of(id, time))
                .isEqualTo(CardCancellationKey.of(id, time.minusNanos(789)))
                .isNotEqualTo(CardCancellationKey.of(id, time.plusNanos(1000)))
                .isNotEqualTo(CardCancellationKey.of(UUID.randomUUID(), time));
    }

    @ParameterizedTest
    @CsvSource({"400,REFUND_REJECTED,true", "401,UNAUTHORIZED_KEY,true", "403,NOT_CANCELABLE_AMOUNT,true",
            "500,NOT_CANCELABLE_AMOUNT,false", "400,PROVIDER_ERROR,false", "400,ALREADY_CANCELED_PAYMENT,false",
            "409,IDEMPOTENT_REQUEST_PROCESSING,false", "403,FORBIDDEN_CONSECUTIVE_REQUEST,false", "400,NEW_CODE,false"})
    @DisplayName("금액 지정과 잔액 전체 취소 모두 분명한 거절만 구별하고 조회 오류는 그대로 둔다")
    void cancellationFailure(int http, String code, boolean rejected) {
        status = http;
        response = JSON.writeValueAsString(java.util.Map.of("code", code, "message", "error-marker"));
        var failure = new Failure(rejected ? FAILED : CHECK_REQUIRED, code);
        assertThat(gateway.cancel(KEY, 30000, id, retryKey)).isEqualTo(failure);
        assertThat(gateway.cancelRemaining(KEY, id, retryKey)).isEqualTo(failure);
        assertThat(gateway.lookup(KEY)).isEqualTo(new Failure(CHECK_REQUIRED, code));
    }

    @ParameterizedTest
    @CsvSource({"400", "401", "500"})
    @DisplayName("조회에서 404가 아닌 거래 없음 코드는 종결 근거로 쓰지 않고 승인과 취소는 그대로 판정한다")
    void notFoundWithout404(int http) {
        status = http;
        response = """
                {"code":"NOT_FOUND_PAYMENT","message":"error-marker"}
                """;
        assertThat(gateway.lookup(KEY)).isEqualTo(new Failure(CHECK_REQUIRED, null));
        assertThat(gateway.confirm(KEY, "ordered", 30000, id))
                .isEqualTo(new Failure(http == 400 ? FAILED : CHECK_REQUIRED, "NOT_FOUND_PAYMENT"));
        assertThat(gateway.cancel(KEY, 30000, id, retryKey)).isEqualTo(new Failure(CHECK_REQUIRED, "NOT_FOUND_PAYMENT"));
    }

    @ParameterizedTest
    @CsvSource({"400,NEW_CODE", "401,INVALID_REQUEST", "503,INVALID_REQUEST", "400,ALREADY_PROCESSED_PAYMENT",
            "409,IDEMPOTENT_REQUEST_PROCESSING", "307,INVALID_REQUEST",
            "400,PROVIDER_ERROR", "400,CARD_PROCESSING_ERROR", "400,INVALID_API_KEY"})
    @DisplayName("모르는 코드·인증 실패·서버 오류·중복·다른 주소 안내는 확인이 필요하다")
    void uncertain(int http, String code) {
        status = http;
        response = "{\"code\":\"" + code + "\",\"message\":\"error-marker\"}";
        var result = gateway.confirm(KEY, "ordered", 30000, id);
        assertThat(result).isEqualTo(new Failure(CHECK_REQUIRED, code));
        assertThat(result.toString()).doesNotContain(code);
        assertThat(calls.get()).isOne();
    }

    @Test
    @DisplayName("깨진 본문·누락·소수 금액·중복 필드는 확인 필요이고 원문은 남기지 않는다")
    void broken(CapturedOutput output) {
        for (String bad : List.of("{broken-marker", "{}", PAYMENT + "{}", PAYMENT.replace("30000", "0.5"),
                PAYMENT.replace("balanceAmount", "totalAmount"), PAYMENT.replace("10:00", "invalid-time"))) {
            response = bad;
            assertThat(gateway.confirm(KEY, "ordered", 30000, id)).isEqualTo(new Failure(CHECK_REQUIRED, null));
        }
        status = 400;
        response = "{\"code\":\"INVALID_REQUEST\",";
        assertThat(gateway.confirm(KEY, "ordered", 30000, id)).isEqualTo(new Failure(CHECK_REQUIRED, null));
        assertThat(gateway.cancel(KEY, 30000, id, retryKey)).isEqualTo(new Failure(CHECK_REQUIRED, null));
        response = "{\"code\":\"INVALID_REQUEST\"}";
        assertThat(gateway.cancelRemaining(KEY, id, retryKey)).isEqualTo(new Failure(CHECK_REQUIRED, "INVALID_REQUEST"));
        assertThat(output.getAll()).doesNotContain("broken-marker", "invalid-time", KEY, SECRET, "response-marker");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("응답 없이 끊겨도 승인과 취소를 다시 보내지 않는다")
    void disconnected(boolean confirm) {
        response = null;
        var result = confirm ? gateway.confirm(KEY, "ordered", 30000, id) : gateway.cancel(KEY, 30000, id, retryKey);
        assertThat(result).isEqualTo(new Failure(CHECK_REQUIRED, null));
        assertThat(calls.get()).isOne();
    }

    @Test
    @DisplayName("머리글 뒤 본문이 오지 않아도 제한 시간 뒤에 확인 필요로 돌려준다")
    void timeout() {
        response = "";
        var slow = new TossCardPaymentGateway(CLIENT, SECRET, origin, Duration.ofMillis(300));
        assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                assertThat(slow.confirm(KEY, "ordered", 30000, id)).isEqualTo(new Failure(CHECK_REQUIRED, null)));
        assertThat(calls.get()).isOne();
    }

    @Test
    @DisplayName("실패한 거래는 수단과 승인 시각이 없어도 상태를 조회한다")
    void aborted() {
        response = PAYMENT.replace("DONE", "ABORTED").replace("\"카드\"", "null")
                .replace("\"2026-12-01T10:00:00+09:00\"", "null");
        assertThat(((Payment) gateway.lookup(KEY)).status()).isEqualTo("ABORTED");
    }

    @ParameterizedTest
    @CsvSource({"'',test_sk_dummy,", "test_ck_dummy,'',", "live_ck_dummy,test_sk_dummy,", "test_ck_dummy,live_sk_dummy,",
            "test_ck_dummy,'test_sk_dummy ',", "test_ck_dummy,test_sk_dummy,jdk.httpclient.enableAllMethodRetry=true",
            "test_ck_dummy,test_sk_dummy,jdk.httpclient.HttpClient.log=headers",
            "test_ck_dummy,test_sk_dummy,javax.net.debug=all"})
    @DisplayName("키가 없거나 잘못된 경우와 재전송·통신 기록을 켠 환경에서는 요청을 보내지 않는다")
    void unavailable(String client, String secret, String setting) {
        assertThat(new TossCardPaymentGateway(new MockEnvironment()).isAvailable()).isFalse();
        var properties = setting == null ? TestPropertyValues.empty() : TestPropertyValues.of(setting);
        var disabled = properties.applyToSystemProperties(() ->
                new TossCardPaymentGateway(client, secret, origin, Duration.ofSeconds(2)));
        assertThat(disabled.isAvailable()).isFalse();
        var failure = new Failure(CHECK_REQUIRED, null);
        assertThat(disabled.confirm(KEY, "ordered", 30000, id)).isEqualTo(failure);
        assertThat(disabled.lookup(KEY)).isEqualTo(failure);
        assertThat(disabled.cancel(KEY, 30000, id, retryKey)).isEqualTo(failure);
        assertThat(calls.get()).isZero();
    }
}
