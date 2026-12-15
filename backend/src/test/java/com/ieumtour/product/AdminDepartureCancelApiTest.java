package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 출발건 행사취소(A-24, POST …/cancel). 시계 2026-12-01 12:00.
 * 예약 픽스처: 1011번(예약 인원 5)에 예약접수 7101(성인 2·유아 1)·취소요청 7103·예약접수 7105와 이미 취소한 7104.
 * 예약 쪽 규칙(이력·결제상태 하나하나)은 예약 담당의 ReservationDepartureCancelTest가 본다. 여기서는 API로 이어지는지만 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureCancelApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    /** id 출발건에 행사취소 본문을 POST로 보낸다. */
    ResultActions cancel(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, post("/api/admin/departures/" + id + "/cancel")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** {fromStatus, reasonType, confirmationDate} 본문. */
    static String body(String fromStatus, String reasonType, String confirmationDate) {
        return "{\"fromStatus\":\"" + fromStatus + "\",\"reasonType\":\"" + reasonType
                + "\",\"confirmationDate\":\"" + confirmationDate + "\"}";
    }

    /** 예약 하나에 입금 한 건을 넣는다. */
    void pay(long reservationId, String type, long amount) {
        jdbcTemplate.update("insert into payment (reservation_id, payment_type, method, amount, paid_at) "
                + "values (?, ?, 'BANK_TRANSFER', ?, now())", reservationId, type, amount);
    }

    /** 출발건 상태 칸을 DB에서 바로 읽는다. */
    String statusOf(long id) {
        return jdbcTemplate.queryForObject("select status from travel_departure where id = ?", String.class, id);
    }

    @Test
    @DisplayName("준비중 출발건을 출발일을 맞게 입력해 행사취소하면 200과 행사취소 상태, 예약이 없으면 두 건수 0")
    void cancelReady() throws Exception {
        cancel(1018, body("READY", "MIN_PAX_NOT_MET", "2026-12-20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(1018))
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancelledReservationCount").value(0))
                .andExpect(jsonPath("$.data.pendingRefundCount").value(0));
        assertThat(statusOf(1018)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("소속 예약이 있으면 취소완료로 바꾸고 받은 돈이 있는 예약만 환불 대기, 좌석은 모두 풀린다")
    void cancelWithReservations() throws Exception {
        pay(7103, "FULL", 450_000);

        cancel(1011, body("OPEN", "MIN_PAX_NOT_MET", "2026-12-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancelledReservationCount").value(3))   // 7104는 이미 취소
                .andExpect(jsonPath("$.data.pendingRefundCount").value(1));
        assertThat(statusOf(1011)).isEqualTo("CANCELLED");
        assertThat(jdbcTemplate.queryForList(
                "select status from reservation where departure_id = 1011", String.class)).containsOnly("CANCELLED");
        assertThat(jdbcTemplate.queryForObject(
                "select reserved_pax from travel_departure where id = 1011", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForList(
                "select reservation_id from refund where status = 'PENDING'", Long.class)).containsExactly(7103L);
    }

    @Test
    @DisplayName("여행완료 예약이 섞이면 409이고 출발건 상태·예약·좌석이 모두 그대로다")
    void completedReservationRollsBack() throws Exception {
        jdbcTemplate.update("update reservation set status = 'COMPLETED' where id = 7105");

        cancel(1011, body("OPEN", "AGENCY", "2026-12-10"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_INVALID_STATUS"))
                .andExpect(jsonPath("$.error.message")
                        .value("여행완료 예약이 있어 행사취소할 수 없습니다. 출발건 상세에서 예약 목록을 확인해 주세요."));
        assertThat(statusOf(1011)).isEqualTo("OPEN");
        assertThat(jdbcTemplate.queryForObject(
                "select status from reservation where id = 7101", String.class)).isEqualTo("REQUESTED");
        assertThat(jdbcTemplate.queryForObject(
                "select reserved_pax from travel_departure where id = 1011", Integer.class)).isEqualTo(5);
    }

    @Test
    @DisplayName("출발 당일(12-01) 출발건은 여행사 사정으로 행사취소할 수 있다")
    void cancelSameDay() throws Exception {
        cancel(1001, body("OPEN", "AGENCY", "2026-12-01")).andExpect(status().isOk());
        assertThat(statusOf(1001)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("화면이 본 상태와 다름·이미 행사취소·출발일이 어제면 409 DEPARTURE_INVALID_STATUS, 상태는 그대로")
    void invalidStatus() throws Exception {
        cancel(1011, body("GUARANTEED", "AGENCY", "2026-12-10"))   // 실제는 모객중
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_INVALID_STATUS"));
        assertThat(statusOf(1011)).isEqualTo("OPEN");

        cancel(1016, body("OPEN", "AGENCY", "2026-11-30"))         // 출발일 11-30, 어제
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_INVALID_STATUS"));
        assertThat(statusOf(1016)).isEqualTo("OPEN");

        jdbcTemplate.update("update travel_departure set status = 'CANCELLED' where id = 1018");
        cancel(1018, body("CANCELLED", "AGENCY", "2026-12-20"))    // 이미 행사취소
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_INVALID_STATUS"));
    }

    @Test
    @DisplayName("입력한 날짜가 출발일과 다르거나 모양이 틀리면 400과 칸 이름 confirmationDate, 상태는 그대로")
    void wrongConfirmationDate() throws Exception {
        for (String date : new String[] {"2026-12-11", "2026/12/10", "2026-12-10T00:00"}) {
            cancel(1011, body("OPEN", "AGENCY", date))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[0].field").value("confirmationDate"));
        }
        assertThat(statusOf(1011)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("날짜가 달라도 상태가 먼저 틀렸으면 409 — 상태 확인이 날짜 확인보다 앞선다")
    void statusCheckedBeforeDate() throws Exception {
        cancel(1016, body("OPEN", "AGENCY", "2026-12-31"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_INVALID_STATUS"));
    }

    @Test
    @DisplayName("사유가 고객 사정·기타·없음이거나 칸이 비면 400, 상태는 그대로")
    void invalidReason() throws Exception {
        cancel(1011, body("OPEN", "CUSTOMER", "2026-12-10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("reasonType"));
        cancel(1011, body("OPEN", "ETC", "2026-12-10")).andExpect(status().isBadRequest());
        cancel(1011, body("OPEN", "HELLO", "2026-12-10")).andExpect(status().isBadRequest());
        cancel(1011, "{\"fromStatus\":\"OPEN\",\"reasonType\":\"AGENCY\"}").andExpect(status().isBadRequest());
        assertThat(statusOf(1011)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("없는 출발건은 404 DEPARTURE_NOT_FOUND")
    void notFound() throws Exception {
        cancel(999999, body("OPEN", "AGENCY", "2026-12-10"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        cancel(1018, body("READY", "AGENCY", "2026-12-20")).andExpect(status().isUnauthorized());
        assertThat(statusOf(1018)).isEqualTo("READY");
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 403이고 상태는 그대로")
    void notAdmin() throws Exception {
        cancel(1018, body("READY", "AGENCY", "2026-12-20")).andExpect(status().isForbidden());
        assertThat(statusOf(1018)).isEqualTo("READY");
    }
}
