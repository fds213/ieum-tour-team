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
@Sql(statements = {"delete from payment", "delete from reservation_status_history",
        "delete from reservation_traveler", "delete from reservation"}, executionPhase = AFTER_TEST_METHOD)
class AdminReservationStatusApiTest {

    private static final String DETAIL = "/api/admin/reservations/7101";
    private static final String URL = DETAIL + "/status";
    private static final String BODY = """
            {"fromStatus":"REQUESTED","fromPaymentStatus":"UNPAID","status":"CONFIRMED","reason":"  일정 확인  "}
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    @WithLoginAdmin
    @DisplayName("입금 정정으로 결제상태만 달라져도 확정을 막고, 최신 상태로 다시 보내면 좌석과 입금대기를 유지한다")
    void confirmAfterVoid() throws Exception {
        mvc.perform(withCsrf(mvc, post(DETAIL + "/payments").contentType("application/json").content("""
                {"paymentType":"DEPOSIT","amount":30000,"depositorName":"김이음",
                 "paidAt":"2026-12-01T11:00:00+09:00","requestId":"%s"}
                """.formatted(UUID.randomUUID())))).andExpect(status().isOk());
        mvc.perform(get(DETAIL)).andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"));
        Long paymentId = jdbc.queryForObject("select id from payment where reservation_id=7101", Long.class);
        mvc.perform(withCsrf(mvc, patch(DETAIL + "/payments/{id}/void", paymentId)
                .contentType("application/json").content("{\"reason\":\"중복 입력\"}"))).andExpect(status().isOk());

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
    @DisplayName("거절·취소·여행완료, 화면과 다른 예약상태, 이미 거절된 예약의 확정은 처리하지 않는다")
    void invalidTransition() throws Exception {
        for (String target : List.of("REJECTED", "CANCELLED", "COMPLETED")) {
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
    @DisplayName("결제상태 누락·잘못된 코드·빈 사유·501자 사유는 400, 없는 예약은 404, CSRF 누락은 403이다")
    void invalidRequest() throws Exception {
        for (String input : List.of(BODY.replace("\"fromPaymentStatus\":\"UNPAID\",", ""),
                BODY.replace("\"UNPAID\"", "0"), BODY.replace("UNPAID", "0"), BODY.replace("\"CONFIRMED\"", "1"),
                BODY.replace("\"REQUESTED\"", "0"), BODY.replace("\"fromStatus\":\"REQUESTED\",", ""),
                BODY.replace("\"  일정 확인  \"", "123"), BODY.replace("일정 확인", "\\u0000"), BODY.replace("일정 확인", "\\u00a0"),
                BODY.replace("UNPAID", "UNKNOWN"), BODY.replace("일정 확인", ""), BODY.replace("일정 확인", "가".repeat(501)))) {
            send(input).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        mvc.perform(withCsrf(mvc, patch(URL.replace("7101", "999999")).contentType("application/json").content(BODY)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("RESERVATION_NOT_FOUND"));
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
    @DisplayName("두 세션이 동시에 확정하면 한 건만 성공하고 확정 이력도 한 건만 남는다")
    void concurrent() throws Exception {
        var first = login(mvc, "test-super");
        var second = login(mvc, "test-super");
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> race(first, start));
            var b = pool.submit(() -> race(second, start));
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(statusCount()).isOne();
    }

    /** 두 요청이 모두 준비된 다음 동시에 보낸다. */
    private int race(MockHttpSession session, CyclicBarrier start) throws Exception {
        var request = withCsrf(mvc, patch(URL).session(session).contentType("application/json").content(BODY));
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
