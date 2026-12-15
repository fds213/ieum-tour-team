package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
@Sql("/reservation/list-fixtures.sql")
@Sql(statements = {"update travel_departure set reserved_pax=5 where id=1011",
        "delete from payment", "delete from reservation_status_history",
        "delete from reservation_traveler", "delete from reservation"}, executionPhase = AFTER_TEST_METHOD)
class AdminReservationStatusApiTest {

    private static final String DETAIL = "/api/admin/reservations/7101";
    private static final String URL = DETAIL + "/status";
    private static final String REJECT = """
            {"fromStatus":"REQUESTED","status":"REJECTED","reason":"  조건 불가  "}
            """;
    private static final String CANCEL = REJECT.replace("REJECTED", "CANCELLED");
    private static final String BODY = """
            {"fromStatus":"REQUESTED","fromPaymentStatus":"UNPAID","status":"CONFIRMED","reason":"  일정 확인  "}
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    @WithLoginAdmin
    @DisplayName("입금 정정으로 결제상태만 달라져도 확정을 막고, 최신 상태로 다시 보내면 좌석과 입금대기를 유지한다")
    void confirmAfterVoid() throws Exception {
        registerDeposit();
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"));
        voidDeposit();

        send(BODY.replace("UNPAID", "DEPOSIT_PAID")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_INVALID_STATUS"));
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.data.confirmedAt").doesNotExist())
                .andExpect(jsonPath("$.data.statusHistory.length()").value(2));
        assertThat(statusCount()).isZero();
        send(BODY).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(7101))
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"));
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.confirmedAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.statusHistory[0].fromValue").value("REQUESTED"))
                .andExpect(jsonPath("$.data.statusHistory[0].toValue").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.statusHistory[0].changedById").value(9001))
                .andExpect(jsonPath("$.data.statusHistory[0].reason").value("일정 확인"))
                .andExpect(jsonPath("$.data.departure.reservedPax").value(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DEPOSIT_PAID", "PAID"})
    @WithLoginAdmin
    @DisplayName("예약금입금과 결제완료 예약을 확정해도 결제상태와 출발건은 유지된다")
    void paid(String payment) throws Exception {
        jdbc.update("update reservation set payment_status=? where id=7101", payment);
        send(BODY.replace("UNPAID", payment).replace("일정 확인", "가".repeat(500))).andExpect(status().isOk());
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.paymentStatus").value(payment))
                .andExpect(jsonPath("$.data.departure.status").value("OPEN"))
                .andExpect(jsonPath("$.data.departure.reservedPax").value(5));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("여행완료·취소요청으로 변경, 화면과 다른 예약상태, 이미 거절된 예약의 확정은 처리하지 않는다")
    void invalidTransition() throws Exception {
        for (String target : List.of("CANCEL_REQUESTED", "COMPLETED")) {
            send(BODY.replace("CONFIRMED", target).replace("\"fromPaymentStatus\":\"UNPAID\",", ""))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("RESERVATION_INVALID_STATUS"));
        }
        send(BODY.replace("REQUESTED", "CONFIRMED")).andExpect(status().isConflict());
        jdbc.update("update reservation set status='REJECTED' where id=7101");
        send(BODY).andExpect(status().isConflict());
        send(BODY.replace("REQUESTED", "REJECTED")).andExpect(status().isConflict());
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.confirmedAt").doesNotExist())
                .andExpect(jsonPath("$.data.departure.reservedPax").value(5));
        assertThat(statusCount()).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("이미 고객이 취소를 요청한 예약은 받은 돈이 없어도 직접 취소·거절할 수 없다")
    void customerCancellationPending() throws Exception {
        jdbc.update("update reservation set status='CANCEL_REQUESTED' where id=7101");
        for (String body : List.of(CANCEL, REJECT)) {
            send(body.replace("REQUESTED", "CANCEL_REQUESTED")).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("RESERVATION_INVALID_STATUS"));
        }
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("CANCEL_REQUESTED"));
        assertThat(seats()).isEqualTo(5);
        assertThat(statusCount()).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("결제상태 누락·잘못된 코드·빈 사유·501자 사유는 400, 없는 예약은 404, CSRF 누락은 403이다")
    void invalidRequest() throws Exception {
        for (String input : List.of(BODY.replace("\"fromPaymentStatus\":\"UNPAID\",", ""),
                BODY.replace("\"UNPAID\"", "0"), BODY.replace("UNPAID", "0"), BODY.replace("\"CONFIRMED\"", "1"),
                BODY.replace("\"REQUESTED\"", "0"), BODY.replace("\"fromStatus\":\"REQUESTED\",", ""),
                BODY.replace("\"  일정 확인  \"", "123"), BODY.replace("일정 확인", "\\u0000"), BODY.replace("일정 확인", "\\u00a0"),
                BODY.replace("UNPAID", "UNKNOWN"), BODY.replace("일정 확인", ""), BODY.replace("일정 확인", "가".repeat(501)))) {
            send(input).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        for (String body : List.of(BODY, REJECT, CANCEL)) {
            mvc.perform(withCsrf(mvc, patch(URL.replace("7101", "999999")).contentType("application/json").content(body)))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("RESERVATION_NOT_FOUND"));
        }
        mvc.perform(patch(URL).contentType("application/json").content(BODY)).andExpect(status().isForbidden());
        assertThat(statusCount()).isZero();
    }

    @Test
    @DisplayName("로그인하지 않으면 예약을 확정할 수 없다")
    void anonymous() throws Exception {
        send(BODY).andExpect(status().isUnauthorized());
        assertThat(statusCount()).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("거절 후 이전 화면의 확정은 409다. 확정 시각 없이 거절 이력 하나와 반환한 3석이 유지된다")
    void rejectBeforeConfirm() throws Exception {
        send(REJECT).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REJECTED"));
        send(BODY).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("RESERVATION_INVALID_STATUS"));
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.confirmedAt").doesNotExist())
                .andExpect(jsonPath("$.data.statusHistory.length()").value(1))
                .andExpect(jsonPath("$.data.statusHistory[0].fromValue").value("REQUESTED"))
                .andExpect(jsonPath("$.data.statusHistory[0].toValue").value("REJECTED"))
                .andExpect(jsonPath("$.data.statusHistory[0].changedById").value(9001))
                .andExpect(jsonPath("$.data.statusHistory[0].createdAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.statusHistory[0].reason").value("조건 불가"))
                .andExpect(jsonPath("$.data.departure.reservedPax").value(2));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("예약확정은 거절할 수 없다. 최신 상태로 취소하면 결제상태는 그대로이고 환불이 생기지 않는다")
    void cancelConfirmed() throws Exception {
        send(BODY).andExpect(status().isOk());
        send(REJECT.replace("REQUESTED", "CONFIRMED")).andExpect(status().isConflict());
        send(CANCEL).andExpect(status().isConflict());
        send(CANCEL.replace("REQUESTED", "CONFIRMED")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"));
        assertThat(seats()).isEqualTo(2);
        assertThat(statusCount()).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from refund where reservation_id=7101", Long.class)).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("입금 등록 뒤 직접 취소는 환불 필요, 입금을 모두 정정하면 다시 조회한 뒤 취소할 수 있다")
    void cancelAfterVoid() throws Exception {
        registerDeposit();
        send(CANCEL).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("RESERVATION_REFUND_REQUIRED"));
        assertThat(seats()).isEqualTo(5);
        assertThat(statusCount()).isZero();
        voidDeposit();
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.paidAmount").value(0));
        send(CANCEL).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(seats()).isEqualTo(2);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("상태 충돌이 환불 필요보다 먼저다. 추가요금만 있어도 좌석을 풀기 전에 환불 필요를 알린다")
    void extraOnly() throws Exception {
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (7101, 'EXTRA', 'BANK_TRANSFER', 5000, now())
                """);
        send(REJECT).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("RESERVATION_REFUND_REQUIRED"));
        assertThat(seats()).isEqualTo(5);
        jdbc.update("update travel_departure set reserved_pax=0 where id=1011");
        send(CANCEL).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("RESERVATION_REFUND_REQUIRED"));
        send(CANCEL.replace("REQUESTED", "CONFIRMED")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_INVALID_STATUS"));
        assertThat(statusCount()).isZero();
        assertThat(seats()).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("좌석을 반환할 수 없으면 예약상태와 관리자 이력도 되돌린다")
    void releaseFailed() throws Exception {
        jdbc.update("update travel_departure set reserved_pax=1 where id=1011");
        send(CANCEL).andExpect(status().isInternalServerError());
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("REQUESTED"));
        assertThat(statusCount()).isZero();
        assertThat(seats()).isOne();
    }

    /** 실제 입금 API로 예약금을 등록한다. */
    private void registerDeposit() throws Exception {
        mvc.perform(withCsrf(mvc, post(DETAIL + "/payments").contentType("application/json").content(depositBody())))
                .andExpect(status().isOk());
    }

    /** 각 등록에 새 요청 번호를 붙인다. */
    private String depositBody() {
        return """
                {"paymentType":"DEPOSIT","amount":30000,"depositorName":"김이음",
                 "paidAt":"2026-12-01T11:00:00+09:00","requestId":"%s"}
                """.formatted(UUID.randomUUID());
    }

    /** 방금 등록한 한 건을 정정한다. */
    private void voidDeposit() throws Exception {
        Long paymentId = jdbc.queryForObject("select id from payment where reservation_id=7101", Long.class);
        mvc.perform(withCsrf(mvc, patch(DETAIL + "/payments/{id}/void", paymentId)
                .contentType("application/json").content("{\"reason\":\"중복 입력\"}"))).andExpect(status().isOk());
    }

    /** 신청자 외의 좌석도 보존되는지 확인한다. */
    private int seats() {
        return jdbc.queryForObject("select reserved_pax from travel_departure where id=1011", Integer.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("두 세션의 확정끼리 또는 거절과 취소가 겹치면 한 건만 성공하고 좌석·이력도 한 번만 반영한다")
    void concurrent(boolean confirming) throws Exception {
        var first = login(mvc, "test-super");
        var second = login(mvc, "test-super");
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> race(first, start, confirming ? BODY : REJECT));
            var b = pool.submit(() -> race(second, start, confirming ? BODY : CANCEL));
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(statusCount()).isOne();
        assertThat(seats()).isEqualTo(confirming ? 5 : 2);
    }

    @Test
    @DisplayName("입금 등록과 직접 취소가 겹치면 한 건만 성공하고 돈을 받았으면 좌석을 유지한다")
    void depositAndCancel() throws Exception {
        var first = login(mvc, "test-super");
        var second = login(mvc, "test-super");
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var payment = pool.submit(() -> {
                var request = withCsrf(mvc, post(DETAIL + "/payments").session(first)
                        .contentType("application/json").content(depositBody()));
                start.await(5, TimeUnit.SECONDS);
                return mvc.perform(request).andReturn().getResponse().getStatus();
            });
            var cancel = pool.submit(() -> race(second, start, CANCEL));
            int paid = payment.get(15, TimeUnit.SECONDS);
            assertThat(List.of(paid, cancel.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
            assertThat(seats()).isEqualTo(paid == 200 ? 5 : 2);
            assertThat(statusCount()).isEqualTo(paid == 200 ? 0 : 1);
            assertThat(jdbc.queryForObject("select count(*) from payment where reservation_id=7101", Long.class))
                    .isEqualTo(paid == 200 ? 1 : 0);
        }
    }

    /** 두 요청이 모두 준비된 다음 동시에 보낸다. */
    private int race(MockHttpSession session, CyclicBarrier start, String body) throws Exception {
        var request = withCsrf(mvc, patch(URL).session(session).contentType("application/json").content(body));
        start.await(5, TimeUnit.SECONDS);
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    /** 상세 화면에서 본 상태와 사유를 보낸다. */
    private ResultActions send(String body) throws Exception {
        return mvc.perform(withCsrf(mvc, patch(URL).contentType("application/json").content(body)));
    }

    /** 입금 이력과 별도로 예약상태 변경 횟수를 센다. */
    private long statusCount() {
        return jdbc.queryForObject("select count(*) from reservation_status_history where reservation_id=7101 and field='STATUS'",
                Long.class);
    }
}
