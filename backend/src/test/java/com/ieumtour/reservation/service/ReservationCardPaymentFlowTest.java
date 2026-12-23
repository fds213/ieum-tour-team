package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.service.DepartureSeatService;
import com.ieumtour.reservation.ReservationApplyApiTest;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.ieumtour.support.AdminLogin;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "CARD_PAYMENT_ENABLED=true", "ieum.card-payment.check-enabled=false",
        "TOSS_TEST_CLIENT_KEY=test_ck_flow", "TOSS_TEST_SECRET_KEY=test_sk_flow"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@WithLoginAdmin
@ExtendWith(OutputCaptureExtension.class)
@Sql({"/member/fixtures.sql", "/reservation/apply-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        statements = "delete from member where id=71", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ReservationCardPaymentFlowTest {
    private static final String APPLY = "/api/reservations";
    private static final String TOKEN = "X-Reservation-Token";
    private static final String REFUNDS = "/api/admin/refunds/";
    private static final String KEY = "payment-" + UUID.randomUUID();
    private static final String TX = "cancel-" + UUID.randomUUID();
    @Autowired MockMvc mvc;
    @Autowired JsonMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired MovableClockConfig.MovableClock clock;
    @Autowired ReservationUnpaidReleaseService release;
    @MockitoSpyBean DepartureSeatService seats;
    @MockitoBean CardPaymentGateway gateway;
    @LocalServerPort int port;
    private final CookieManager cookies = new CookieManager();
    private final Map<String, Payment> paid = new HashMap<>();
    private long id;
    private String token;
    private String base;
    private String admin;
    private String confirmUrl;
    private String body;

    /** 업체는 승인한 금액과 주문만 조회·취소할 수 있다. */
    @BeforeEach
    void setup() {
        clock.reset();
        db.update("update travel_departure set reserved_pax=0 where id=4001");
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.confirm(any(), any(), anyLong(), any())).thenAnswer(call -> {
            outsideTransaction();
            long amount = call.getArgument(2);
            var payment = new Payment(call.getArgument(1), call.getArgument(0), "KRW", amount, amount,
                    "카드", false, "DONE", clock.instant(), true, List.of());
            paid.put(payment.paymentKey(), payment);
            return payment;
        });
        when(gateway.lookup(any())).thenAnswer(call -> {
            outsideTransaction();
            return paid.get(call.getArgument(0));
        });
        when(gateway.cancel(any(), anyLong(), any(), any())).thenAnswer(call -> {
            outsideTransaction();
            var p = paid.get(call.getArgument(0));
            assertThat((long) call.getArgument(1)).isEqualTo(p.totalAmount());
            var cancel = new CardPaymentGateway.Cancellation(TX + p.orderId(), call.getArgument(2).toString(),
                    p.totalAmount(), "DONE", clock.instant());
            return new Payment(p.orderId(), p.paymentKey(), "KRW", p.totalAmount(), 0, "카드", false,
                    "CANCELED", p.approvedAt(), true, List.of(cancel));
        });
    }

    /** 통신하는 동안 DB 트랜잭션을 잡지 않는다. */
    private void outsideTransaction() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    /** 실제 신청서로 예약하고 응답에서 비회원 권한을 얻는다. */
    private void apply(String method) throws Exception {
        var form = mapper.readTree(ReservationApplyApiTest.VALID).asObject().put("paymentMethod", method);
        if (method.equals("CARD")) {
            form.put("paymentPlan", "DEPOSIT").put("expectedDepositAmount", 100000);
        }
        var data = ok(send(post(APPLY), form.toString()));
        token = data.path("accessToken").asString();
        String number = data.path("reservationNo").asString();
        id = db.queryForObject("select id from reservation where reservation_no=?", Long.class, number);
        base = APPLY + "/" + number + "/card-payments";
        admin = "/api/admin/reservations/" + id;
    }

    /** 이번 결제 금액을 확인하고 결제창에서 돌아올 승인 요청을 준비한다. */
    private void prepare(long amount) throws Exception {
        var order = ok(send(post(base).header(TOKEN, token), ""));
        assertThat(order.path("amount").asLong()).isEqualTo(amount);
        confirmUrl = base + "/" + order.path("orderId").asString() + "/confirm";
        body = mapper.writeValueAsString(Map.of("paymentKey", KEY + UUID.randomUUID(), "amount", amount));
    }

    /** 결제창에서 돌아온 비회원의 승인 요청이다. */
    private ResultActions approve() throws Exception {
        return send(post(confirmUrl).header(TOKEN, token), body);
    }

    /** 직접 취소와 환불 등록을 함께 한다. */
    private ResultActions refund(int total) throws Exception {
        return send(post(admin + "/refunds"), """
                {"fromStatus":"REQUESTED","status":"CANCELLED","reasonType":"CUSTOMER","reason":"일정 변경",
                 "expectedPaidTotal":%d,"cancelFee":0}
                """.formatted(total));
    }

    /** 본문과 CSRF 쿠키·헤더를 함께 보낸다. */
    private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
        return mvc.perform(withCsrf(mvc, request.contentType("application/json").content(json)));
    }

    /** 성공 응답의 데이터만 읽는다. */
    private JsonNode ok(ResultActions result) throws Exception {
        var response = result.andExpect(status().isOk()).andReturn().getResponse();
        return mapper.readTree(response.getContentAsByteArray()).path("data");
    }

    @Test
    @DisplayName("예약금·잔금 승인과 두 입금의 취소, 거절·통신 예외 뒤에도 서버 기록에 식별값이 없다")
    void cardFlow(CapturedOutput output) throws Exception {
        apply("CARD");
        String firstToken = token;
        prepare(100000);
        assertThat(ok(approve()).path("paymentStatus").asString()).isEqualTo("DEPOSIT_PAID");
        prepare(400000);
        assertThat(ok(approve()).path("paymentStatus").asString()).isEqualTo("PAID");
        var pending = ok(refund(500000));
        assertThat(pending.path("paymentStatus").asString()).isEqualTo("REFUND_PENDING");
        var done = ok(send(post(REFUNDS + pending.path("id").asLong() + "/card-cancellations"), ""));
        assertThat(done.path("paymentStatus").asString()).isEqualTo("REFUNDED");
        assertThat(done.path("cardCancellations")).hasSize(2);
        verify(gateway, times(2)).lookup(any());
        verify(gateway, times(2)).cancel(any(), anyLong(), any(), any());
        apply("CARD");
        doAnswer(call -> {
            outsideTransaction();
            return new CardPaymentGateway.Failure(CardPaymentGateway.FailureType.FAILED, "REJECT_CARD_COMPANY");
        }).doAnswer(call -> {
            outsideTransaction();
            throw new IllegalStateException(KEY);
        }).when(gateway).confirm(any(), any(), anyLong(), any());
        prepare(100000);
        assertThat(ok(approve()).path("status").asString()).isEqualTo("FAILED");
        prepare(100000);
        assertThat(ok(approve()).path("status").asString()).isEqualTo("CHECK_REQUIRED");
        for (String value : List.of("test_ck_flow", "test_sk_flow", KEY, TX, firstToken, token)) {
            assertThat(output.getAll().contains(value)).isFalse();
        }
    }

    @Test
    @DisplayName("카드를 켜도 무통장 신청·입금·정정·환불·이체와 미입금 자동 해제가 된다")
    void transfer() throws Exception {
        apply("BANK_TRANSFER");
        String payment = """
                {"paymentType":"FULL","amount":500000,"depositorName":"예시","paidAt":"2026-12-01T12:00:00+09:00",
                 "requestId":"%s"}
                """;
        var first = ok(send(post(admin + "/payments"), payment.formatted(UUID.randomUUID())));
        String voidUrl = admin + "/payments/" + first.path("id").asLong() + "/void";
        ok(send(patch(voidUrl), "{\"reason\":\"중복\"}").andExpect(jsonPath("$.data.paymentStatus").value("UNPAID")));
        ok(send(post(admin + "/payments"), payment.formatted(UUID.randomUUID()))
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID")));
        long refund = ok(refund(500000)).path("id").asLong();
        ok(send(patch(REFUNDS + refund), """
                {"fromStatus":"PENDING","status":"DONE","refundBank":"예시은행","refundAccount":"0000000000",
                 "refundHolder":"예시예약자"}
                """).andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED")));
        clearInvocations(seats);
        apply("BANK_TRANSFER");
        clock.advance(Duration.ofDays(3).plusHours(6));
        release.releaseIfOverdue(id);
        assertReleased("CANCELLED", 1);
        verify(gateway, never()).confirm(any(), any(), anyLong(), any());
    }

    /** 행사취소는 다른 예약을 먼저 넣고, 환불 등록은 예약금을 받은 뒤 잔금 승인을 겹친다. */
    private void ready(String action) throws Exception {
        if (action.equals("EVENT")) {
            apply("BANK_TRANSFER");
        }
        clock.advance(Duration.ofHours(6).minusSeconds(1));
        apply("CARD");
        if (action.equals("RELEASE")) {
            db.update("update reservation set deposit_due_at=? where id=?", Timestamp.from(clock.instant()), id);
        }
        prepare(100000);
        if (action.equals("REFUND")) {
            ok(approve());
            prepare(400000);
        }
        clearInvocations(gateway);
    }

    /** 마감 직후의 자동 해제 또는 관리자가 좌석을 반환하는 네 경로를 실행한다. */
    private void cancel(String action, boolean first) throws Exception {
        if (action.equals("RELEASE")) {
            clock.advance(Duration.ofSeconds(1));
            release.releaseIfOverdue(id);
            return;
        }
        var result = switch (action) {
            case "REFUND" -> refund(100000);
            case "EVENT" -> send(post("/api/admin/departures/4001/cancel"), """
                    {"fromStatus":"OPEN","reasonType":"AGENCY","confirmationDate":"2026-12-20"}
                    """);
            default -> send(patch(admin + "/status"), """
                    {"fromStatus":"REQUESTED","fromPaymentStatus":"UNPAID","status":"%s","reason":"일정 변경"}
                    """.formatted(action));
        };
        result.andExpect(first ? status().isOk() : status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {"RELEASE", "CANCELLED", "REJECTED", "REFUND", "EVENT"})
    @DisplayName("취소가 먼저면 예약 잠금을 기다리던 승인은 만료로 거절하고 업체에 보내지 않는다")
    void cancelFirst(String action) throws Exception {
        ready(action);
        var late = new FutureTask<>(this::approve);
        DepartureSeatService target = AopTestUtils.getUltimateTargetObject(seats);
        doAnswer(call -> {
            Thread.startVirtualThread(late);
            awaitLock();
            return call.callRealMethod();
        }).when(target).releaseSeats(anyLong(), anyInt());
        cancel(action, true);
        late.get(10, TimeUnit.SECONDS).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_EXPIRED"));
        verify(gateway, never()).confirm(any(), any(), anyLong(), any());
        assertThat(db.queryForObject("""
                select status from card_payment_attempt where reservation_id=? and status <> 'APPROVED'
                """, String.class, id)).isEqualTo("EXPIRED");
        assertReleased(action.equals("REJECTED") ? action : "CANCELLED", action.equals("EVENT") ? 2 : 1);
    }

    /** 좌석 반환 호출과 최종 점유 수를 함께 검사한다. */
    private void assertReleased(String state, int count) {
        verify(seats).releaseSeats(4001L, count);
        assertThat(db.queryForObject("select status from reservation where id=?", String.class, id)).isEqualTo(state);
        assertThat(db.queryForObject("select reserved_pax from travel_departure where id=4001", Integer.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"RELEASE", "CANCELLED", "REJECTED", "REFUND", "EVENT"})
    @DisplayName("승인 응답을 기다리면 해제는 건너뛰고 직접 취소·거절·환불·행사취소는 409이며 다른 예약도 그대로다")
    void approvalFirst(String action) throws Exception {
        ready(action);
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        doAnswer(call -> {
            outsideTransaction();
            started.countDown();
            assertThat(finish.await(10, TimeUnit.SECONDS)).isTrue();
            return new CardPaymentGateway.Failure(CardPaymentGateway.FailureType.FAILED, "REJECT_CARD_COMPANY");
        }).when(gateway).confirm(any(), any(), anyLong(), any());
        try (var pool = Executors.newSingleThreadExecutor()) {
            var response = pool.submit(this::approve);
            try {
                assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
                var before = snapshot();
                cancel(action, false);
                assertThat(snapshot()).isEqualTo(before);
                verify(seats, never()).releaseSeats(anyLong(), anyInt());
            } finally {
                finish.countDown();
            }
            response.get(10, TimeUnit.SECONDS).andExpect(jsonPath("$.data.status").value("FAILED"));
        }
    }

    /** 출발건과 모든 예약, 주문·입금·환불·이력을 비교한다. */
    private List<?> snapshot() {
        return List.of(db.queryForList("select * from travel_departure where id=4001"),
                db.queryForList("select * from reservation order by id"),
                db.queryForList("select id,status,updated_at from card_payment_attempt order by id"),
                db.queryForList("select id,amount,voided_at from payment order by id"),
                db.queryForList("select * from refund"), db.queryForList("select * from reservation_status_history order by id"));
    }

    /** 추측으로 기다리지 않고 PostgreSQL에서 승인 요청의 잠금 대기를 확인한다. */
    private void awaitLock() {
        Awaitility.await().atMost(5, TimeUnit.SECONDS).until(() -> db.queryForObject("""
                select exists(select from pg_stat_activity where wait_event_type='Lock' and query like '%reservation%')
                """, Boolean.class));
    }

    @Test
    @DisplayName("예약 잠금 중 회원 판이 바뀌면 승인은 401이고 내장 서버의 회원 세션도 끝난다")
    void memberSession() throws Exception {
        apply("CARD");
        prepare(100000);
        db.update("insert into member (id,name,phone,email,password_hash) values (71,'회원','01000000000',?,?)",
                "test@example.org", AdminLogin.PASSWORD_HASH);
        db.update("update reservation set member_id=71 where id=?", id);
        try (var browser = HttpClient.newBuilder().cookieHandler(cookies).build();
             var blocker = db.getDataSource().getConnection()) {
            String login = mapper.writeValueAsString(Map.of("email", "test@example.org", "password", AdminLogin.PASSWORD));
            assertThat(request(browser, "/api/ping", null)).isEqualTo(200);
            assertThat(request(browser, "/api/auth/login", login)).isEqualTo(200);
            blocker.setAutoCommit(false);
            blocker.createStatement().execute("select id from reservation for update");
            var approval = browser.sendAsync(http(confirmUrl.replace("/api/", "/api/me/"), body),
                    HttpResponse.BodyHandlers.discarding());
            awaitLock();
            db.update("update member set session_version=1 where id=71");
            blocker.rollback();
            assertThat(approval.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(401);
            verify(gateway, never()).confirm(any(), any(), anyLong(), any());
            // 판 불일치만으로 다음 요청이 거절되는 경우를 걸러 낸다.
            db.update("update member set session_version=0 where id=71");
            assertThat(request(browser, "/api/me", null)).isEqualTo(401);
        }
    }

    /** 한 브라우저의 쿠키를 공유하며 내장 서버의 응답 코드만 본다. */
    private int request(HttpClient browser, String path, String content) throws Exception {
        return browser.send(http(path, content), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    /** 로그인 뒤에는 새로 받은 CSRF 쿠키를 쓴다. */
    private HttpRequest http(String path, String content) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(12));
        if (content != null) {
            var csrf = cookies.getCookieStore().getCookies().stream()
                    .filter(c -> c.getName().equals("XSRF-TOKEN")).findFirst().orElseThrow();
            request.header("Content-Type", "application/json").header("X-XSRF-TOKEN", csrf.getValue())
                    .POST(HttpRequest.BodyPublishers.ofString(content));
        }
        return request.build();
    }
}
