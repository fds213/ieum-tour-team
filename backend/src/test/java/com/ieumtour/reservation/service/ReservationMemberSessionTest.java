package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.ReservationApplyApiTest;
import com.ieumtour.support.AdminLogin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.json.JsonMapper;

class ReservationMemberSessionTest extends ReservationCardTestSupport {
    private static final String MINE = "/api/me/reservations/" + NO + "/card-payments";
    private static final String LOGOUT = "/api/members/logout";
    private static final String ME = "/api/me";
    private final CookieManager cookies = new CookieManager();
    @LocalServerPort int port;
    @Autowired JsonMapper mapper;
    @Autowired BeforeController beforeController;

    /** 필터를 통과하고 컨트롤러 인자를 읽기 직전에 같은 쿠키로 실제 로그아웃을 마친다. */
    @TestConfiguration(proxyBeanMethods = false)
    static class BeforeController implements WebMvcConfigurer, HandlerInterceptor {
        private volatile Callable<Integer> logout;

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(this);
        }

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws Exception {
            if (request.getHeader("X-Test-Logout") != null) {
                assertThat(request.getAttribute("memberMe")).isNotNull();
                assertThat(logout.call()).isEqualTo(200);
                assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            }
            return true;
        }
    }

    enum Change { RESET, RESET_LOGIN, LOGIN, LOGOUT, DISABLED, EXPIRED }

    @BeforeEach
    void account() {
        db.update("update member set email=?, password_hash=? where id=71", "test@example.org", AdminLogin.PASSWORD_HASH);
        db.update("update reservation set member_id=71 where id=71");
    }

    @Test
    @DisplayName("본문 검사 전 판 번호가 달라진 회원이면 인증이 남아 있는 세션을 끝낸다")
    void invalidBeforeBody() throws Exception {
        var session = member(71);
        db.update("update member set session_version=1 where id=71");
        mvc.perform(withCsrf(mvc, post(MINE).session(session))).andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(Change.class)
    @DisplayName("출발건 잠금을 기다린 신청은 이전 로그인으로 예약하지 않고 새 로그인을 유지한다")
    void booking(Change change) throws Exception {
        rejectAfterLock(change, "select id from travel_departure where id=4001 for update",
                "/api/reservations", ReservationApplyApiTest.VALID);
        unchangedBooking();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("필터 통과 후 로그아웃하면 회원 표시와 관계없이 비회원 신청으로 바꾸지 않는다")
    void beforeBooking(boolean marked) throws Exception {
        logoutBeforeController("/api/reservations", ReservationApplyApiTest.VALID, marked);
        unchangedBooking();
    }

    @Test
    @DisplayName("필터 통과 직후 로그아웃한 신청은 잔여 좌석 확인 전에 401로 거절한다")
    void beforeFullDeparture() throws Exception {
        db.update("update travel_departure set max_pax=5 where id=4001");
        logoutBeforeController("/api/reservations", ReservationApplyApiTest.VALID, true);
        unchangedBooking();
    }

    enum BookingCondition { FULL, CLOSED, STOPPED }

    @ParameterizedTest
    @CsvSource({
            "FULL, true, 401, UNAUTHORIZED",
            "CLOSED, true, 401, UNAUTHORIZED",
            "STOPPED, true, 401, UNAUTHORIZED",
            "FULL, false, 409, DEPARTURE_NOT_BOOKABLE",
            "CLOSED, false, 409, DEPARTURE_NOT_BOOKABLE",
            "STOPPED, false, 404, DEPARTURE_NOT_FOUND"
    })
    @DisplayName("출발건 잠금 대기 중 로그아웃하면 만석·마감·판매 중지보다 회원 인증 오류가 먼저다")
    void bookingAfterWait(BookingCondition condition, boolean logout, int status, String code) throws Exception {
        if (condition == BookingCondition.FULL) {
            db.update("update travel_departure set max_pax=5 where id=4001");
        } else if (condition == BookingCondition.CLOSED) {
            db.update("update travel_departure set status='CLOSED' where id=4001");
        }
        try (var browser = HttpClient.newBuilder().cookieHandler(cookies).build();
             var blocker = db.getDataSource().getConnection()) {
            login(browser);
            blocker.setAutoCommit(false);
            try (var lock = blocker.createStatement()) {
                lock.execute("select id from travel_departure where id=4001 for update");
            }
            var form = http("/api/reservations", ReservationApplyApiTest.VALID);
            var pending = browser.sendAsync(form, HttpResponse.BodyHandlers.ofString());
            awaitBlockedBy(blocker);
            if (condition == BookingCondition.STOPPED) {
                // 첫 상품 검사는 통과하고 잠금 뒤 최신 상품을 읽을 때만 판매 중지다.
                assertThat(db.update("update travel_product set status='STOPPED' where id=401")).isOne();
            }
            if (logout) {
                assertThat(request(browser, LOGOUT, "")).isEqualTo(200);
            }
            blocker.rollback();
            var response = pending.get(10, TimeUnit.SECONDS);
            assertThat(response.statusCode()).isEqualTo(status);
            assertThat(mapper.readTree(response.body()).at("/error/code").asString()).isEqualTo(code);
            assertThat(request(browser, ME, null)).isEqualTo(logout ? 401 : 200);
            unchangedBooking();
        }
    }

    private void unchangedBooking() {
        assertThat(db.queryForObject("select reserved_pax from travel_departure where id=4001", Integer.class)).isEqualTo(5);
        assertThat(db.queryForObject("select count(*) from reservation", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from terms_agreement", Integer.class)).isZero();
    }

    @ParameterizedTest
    @EnumSource(Change.class)
    @DisplayName("예약 잠금을 기다린 주문 준비는 이전 로그인으로 주문하지 않고 새 로그인을 유지한다")
    void prepare(Change change) throws Exception {
        rejectAfterLock(change, "select id from reservation where id=71 for update", MINE, "");
        assertThat(db.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }

    @Test
    @DisplayName("필터 통과 후 로그아웃하면 회원 주문 준비를 401로 거절한다")
    void beforePrepare() throws Exception {
        logoutBeforeController(MINE, "", false);
        assertThat(db.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }

    @Test
    @DisplayName("필터 통과 직후 로그아웃한 주문 준비는 소유자 확인 전에 401로 거절한다")
    void beforeOtherReservation() throws Exception {
        logoutBeforeController(MINE.replace(NO, "IE-261201-TEST72"), "", false);
        assertThat(db.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }

    @Test
    @DisplayName("필터 통과 직후 로그아웃하면 예약금이 바뀌어도 준비된 주문을 교체하지 않는다")
    void beforeReplacingOrder() throws Exception {
        changedDeposit();
        logoutBeforeController(MINE, "", false);
        unchangedOrder();
    }

    private void logoutBeforeController(String path, String body, boolean marked) throws Exception {
        try (var browser = HttpClient.newBuilder().cookieHandler(cookies).build()) {
            login(browser);
            var calls = new AtomicInteger();
            beforeController.logout = () -> {
                calls.incrementAndGet();
                return request(browser, LOGOUT, "");
            };
            var builder = HttpRequest.newBuilder(http(path, body), (name, value) -> true)
                    .header("X-Test-Logout", "true");
            if (marked) {
                builder.header("X-Member-Reservation", "true");
            }
            var response = browser.send(builder.build(), HttpResponse.BodyHandlers.discarding());
            assertThat(request(browser, ME, null)).isEqualTo(401);
            assertThat(calls.get()).isOne();
            assertThat(response.statusCode()).isEqualTo(401);
            counts(0, 0);
        } finally {
            beforeController.logout = null;
        }
    }

    @Test
    @DisplayName("이미 준비한 카드 주문은 이전 토큰이나 재로그인 전 요청으로 교체할 수 없다")
    void keepReadyOrder() throws Exception {
        changedDeposit();
        mvc.perform(withCsrf(mvc, post(BASE).header(TOKEN, token))).andExpect(status().isForbidden());
        rejectAfterLock(Change.LOGIN, "select id from reservation where id=71 for update", MINE, "");
        unchangedOrder();
    }

    private void changedDeposit() {
        db.update("update reservation set member_id=null where id=71");
        prepareGuest();
        db.update("update reservation set member_id=71, deposit_amount=31000 where id=71");
    }

    private void unchangedOrder() {
        assertThat(db.queryForObject("select order_id from card_payment_attempt", String.class)).isEqualTo(order);
        assertThat(db.queryForObject("select amount from card_payment_attempt where status='READY'", Long.class))
                .isEqualTo(30000L);
    }

    private static final String CONFIRM = "{\"paymentKey\":\"session-test\",\"amount\":30000}";

    /** 회원의 실제 준비 주문으로 승인 주소를 만든다. */
    private String confirmPath() throws Exception {
        mvc.perform(withCsrf(mvc, post(MINE).session(member(71)))).andExpect(status().isOk());
        return MINE + "/" + db.queryForObject("select order_id from card_payment_attempt", String.class) + "/confirm";
    }

    @ParameterizedTest
    @EnumSource(Change.class)
    @DisplayName("예약 잠금 대기 중 인증이 바뀌면 승인하지 않고 주문은 준비 상태로 남긴다")
    void confirm(Change change) throws Exception {
        rejectAfterLock(change, "select id from reservation where id=71 for update", confirmPath(), CONFIRM);
        assertThat(db.queryForObject("select status from card_payment_attempt", String.class)).isEqualTo("READY");
    }

    @ParameterizedTest
    @EnumSource(Change.class)
    @DisplayName("결제 키 잠금을 기다리다 인증이 바뀌어도 승인 전에 다시 거절한다")
    void waitForKey(Change change) throws Exception {
        String lock = "select pg_advisory_xact_lock(506," + "session-test".hashCode() + ")";
        rejectAfterLock(change, lock, confirmPath(), CONFIRM);
        assertThat(db.queryForObject("select status from card_payment_attempt", String.class)).isEqualTo("READY");
    }

    @Test
    @DisplayName("필터 통과 후 로그아웃하면 회원 승인을 401로 거절하고 준비 주문을 유지한다")
    void beforeConfirm() throws Exception {
        logoutBeforeController(confirmPath(), CONFIRM, false);
        assertThat(db.queryForObject("select status from card_payment_attempt", String.class)).isEqualTo("READY");
    }

    @Test
    @DisplayName("필터 통과 후 로그아웃하면 회원 결과 조회도 401로 거절한다")
    void beforeResult() throws Exception {
        logoutBeforeController(confirmPath().replace("/confirm", ""), null, false);
    }

    @Test
    @DisplayName("승인 요청이 업체에 도착한 뒤 로그아웃해도 입금은 한 번 기록한다")
    void logoutAfterStart() throws Exception {
        try (var browser = HttpClient.newBuilder().cookieHandler(cookies).build()) {
            login(browser);
            when(gateway.confirm(any(), any(), anyLong(), any())).thenAnswer(call -> {
                assertThat(request(browser, LOGOUT, "")).isEqualTo(200);
                return new CardPaymentGateway.Payment(call.getArgument(1), call.getArgument(0), "KRW", 30000, 30000,
                        "카드", false, "DONE", clock.instant(), true, List.of());
            });
            assertThat(request(browser, confirmPath(), CONFIRM)).isEqualTo(200);
            assertThat(request(browser, ME, null)).isEqualTo(401);
            counts(1, 1);
        }
    }

    /** 같은 브라우저에서 이전 요청이 실제로 잠금을 기다리는 동안 다른 탭의 동작을 마친다. */
    private void rejectAfterLock(Change change, String lock, String path, String body) throws Exception {
        try (var browser = HttpClient.newBuilder().cookieHandler(cookies).build();
             var blocker = db.getDataSource().getConnection()) {
            login(browser);
            blocker.setAutoCommit(false);
            blocker.createStatement().execute(lock);
            var response = browser.sendAsync(http(path, body), HttpResponse.BodyHandlers.discarding());
            awaitBlockedBy(blocker);
            if (change == Change.RESET || change == Change.RESET_LOGIN) {
                db.update("update member set session_version=1 where id=71");
            }
            if (change == Change.DISABLED) {
                db.update("update member set status='DISABLED' where id=71");
            } else if (change == Change.EXPIRED) {
                clock.advance(Duration.ofHours(12));
            }
            boolean relogin = change == Change.RESET_LOGIN || change == Change.LOGIN;
            if (relogin) {
                login(browser);
            } else if (change == Change.LOGOUT) {
                assertThat(request(browser, LOGOUT, "")).isEqualTo(200);
            }
            blocker.rollback();
            assertThat(response.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(401);
            if (change == Change.RESET) {
                // 판 번호 불일치만으로 401이 나는 경우와 세션이 끝난 경우를 구분한다.
                db.update("update member set session_version=0 where id=71");
            }
            if (change == Change.DISABLED) {
                db.update("update member set status='ACTIVE' where id=71");
            }
            clock.reset();
            assertThat(request(browser, ME, null)).isEqualTo(relogin ? 200 : 401);
            counts(0, 0);
        }
    }

    /** 같은 시각에 같은 계정으로 다시 로그인해도 새 인증이다. */
    private void login(HttpClient browser) throws Exception {
        var body = mapper.writeValueAsString(Map.of("email", "test@example.org", "password", AdminLogin.PASSWORD));
        assertThat(request(browser, "/api/ping", null)).isEqualTo(200);
        assertThat(request(browser, "/api/auth/login", body)).isEqualTo(200);
        assertThat(request(browser, ME, null)).isEqualTo(200);
    }

    /** 내장 서버의 응답 코드를 확인한다. */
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
