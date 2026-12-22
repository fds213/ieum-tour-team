package com.ieumtour.reservation.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.StreamingHttpOutputMessage;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
class TossCardPaymentGateway implements CardPaymentGateway {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build();
    private final JdkClientHttpRequestFactory requests;
    private final String paymentsUrl;
    private final String secretKey;

    /** 키가 없어도 서버는 시작한다. 주소와 응답 대기 시간은 실행 설정으로 바꾸지 않는다. */
    @Autowired
    TossCardPaymentGateway(Environment environment) {
        this(environment.getProperty("TOSS_TEST_CLIENT_KEY", ""), environment.getProperty("TOSS_TEST_SECRET_KEY", ""),
                "https://api.tosspayments.com", Duration.ofSeconds(60));
    }

    /** 시험에서는 같은 클라이언트로 로컬 서버를 부른다. */
    TossCardPaymentGateway(String clientKey, String secretKey, String origin, Duration timeout) {
        this.secretKey = secretKey;
        this.paymentsUrl = origin + "/v1/payments/";
        if (!clientKey.matches("test_ck\\S+") || !secretKey.matches("test_sk\\S+") || !safeClientSettings()) {
            this.requests = null;
            return;
        }
        // HTTP/2 스트림 재전송과 다른 주소로의 인증 정보 전달을 막는다.
        var client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(timeout).build();
        this.requests = new JdkClientHttpRequestFactory(client);
        requests.setReadTimeout(timeout);
    }

    /** JDK가 POST를 다시 보내거나 주소·인증 헤더를 출력하도록 설정돼 있으면 요청을 막는다. */
    private static boolean safeClientSettings() {
        String retry = "jdk.httpclient.enableAllMethodRetry";
        String log = "jdk.httpclient.HttpClient.log";
        var defaults = new Properties();
        try (var in = Files.newInputStream(Path.of(System.getProperty("java.home"), "conf", "net.properties"))) {
            defaults.load(in);
            return "false".equalsIgnoreCase(System.getProperty(retry, defaults.getProperty(retry, "false")))
                    && System.getProperty(log, defaults.getProperty(log, "")).isBlank()
                    && System.getProperty("jdk.internal.httpclient.debug", "").isBlank()
                    && System.getProperty("javax.net.debug") == null;
        } catch (IOException | IllegalArgumentException ignored) {
            return false;
        }
    }

    /** 시험용 키가 모두 있어야 기존 주문도 처리할 수 있다. */
    @Override
    public boolean isAvailable() {
        return requests != null;
    }

    /** 예약자의 정보는 보내지 않는다. */
    @Override
    public Result confirm(String paymentKey, String orderId, long amount, UUID requestId) {
        return exchange("confirm", Map.of("paymentKey", paymentKey, "orderId", orderId, "amount", amount), requestId);
    }

    /** 두 탭에서 같은 주문을 인증할 수 있어 결제 식별값으로 조회한다. */
    @Override
    public Result lookup(String paymentKey) {
        return exchange(UriUtils.encode(paymentKey, StandardCharsets.UTF_8), null, null);
    }

    /** 주문과 맞지 않는 승인은 남은 금액이 달라져도 요청 본문이 같도록 금액을 생략한다. */
    @Override
    public Result cancelRemaining(String paymentKey, UUID requestId, UUID retryKey) {
        return exchange(UriUtils.encode(paymentKey, StandardCharsets.UTF_8) + "/cancel",
                Map.of("cancelReason", requestId), retryKey);
    }

    /** 환불은 입금별로 배분한 금액을 명시한다. */
    @Override
    public Result cancel(String paymentKey, long amount, UUID requestId, UUID retryKey) {
        return exchange(UriUtils.encode(paymentKey, StandardCharsets.UTF_8) + "/cancel",
                Map.of("cancelReason", requestId, "cancelAmount", amount), retryKey);
    }

    // 토스 결제 취소 오류 표(2026-12-22). 일시 오류·앞 요청 처리 중·이미 취소됨은 제외한다.
    private static final Map<Integer, Set<String>> CANCEL_REJECTED = Map.of(
            400, Set.of("EXCEED_CANCEL_AMOUNT_DISCOUNT_AMOUNT", "INVALID_REQUEST", "REFUND_REJECTED",
                    "INVALID_CANCEL_REQUEST_ID", "NOT_MATCHES_REFUNDABLE_AMOUNT"),
            401, Set.of("UNAUTHORIZED_KEY"),
            403, Set.of("NOT_CANCELABLE_AMOUNT", "FORBIDDEN_REQUEST", "NOT_CANCELABLE_PAYMENT",
                    "EXCEED_MAX_REFUND_DUE", "NOT_ALLOWED_PARTIAL_REFUND", "INCORRECT_BASIC_AUTH_FORMAT",
                    "NOT_CANCELABLE_PAYMENT_FOR_DORMANT_USER", "EXCEED_CANCEL_LIMIT"),
            404, Set.of("NOT_FOUND_PAYMENT"));

    /** 원문이나 경로가 든 예외는 밖으로 넘기지 않는다. */
    private Result exchange(String path, Map<String, Object> body, UUID requestId) {
        if (!isAvailable() || path.matches("\\.{1,2}(/cancel)?")) {
            return new Failure(FailureType.CHECK_REQUIRED, null);
        }
        try {
            var request = requests.createRequest(URI.create(paymentsUrl + path),
                    body == null ? HttpMethod.GET : HttpMethod.POST);
            request.getHeaders().setBasicAuth(secretKey, "");
            if (body != null) {
                request.getHeaders().set("Idempotency-Key", requestId.toString());
                request.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                byte[] bytes = JSON.writeValueAsBytes(body);
                request.getHeaders().setContentLength(bytes.length);
                // JVM 설정과 무관하게 같은 본문을 두 번 쓰지 않는다.
                var sent = new AtomicBoolean();
                ((StreamingHttpOutputMessage) request).setBody(out -> {
                    if (sent.getAndSet(true)) throw new IOException("결제 요청 재전송 금지");
                    out.write(bytes);
                });
            }
            try (var response = request.execute()) {
                int status = response.getStatusCode().value();
                var data = JSON.readTree(response.getBody());
                if (body == null) {
                    return TossPaymentResponse.readLookup(status, data);
                }
                var result = TossPaymentResponse.read(status, data, path.equals("confirm"));
                if (path.endsWith("/cancel") && result instanceof Failure error
                        && CANCEL_REJECTED.getOrDefault(status, Set.of()).contains(error.code())
                        && data.path("message").isString() && !data.path("message").stringValue().isBlank()) {
                    return new Failure(FailureType.FAILED, error.code());
                }
                return result;
            }
        } catch (IOException | RuntimeException ignored) {
            return new Failure(FailureType.CHECK_REQUIRED, null);
        }
    }
}
