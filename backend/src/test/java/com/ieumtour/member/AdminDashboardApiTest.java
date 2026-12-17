package com.ieumtour.member;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Transactional
@Sql({"/member/fixtures.sql", "/member/dashboard.sql"})
class AdminDashboardApiTest {

    private static final String URL = "/api/admin/dashboard";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    @DisplayName("로그인하지 않으면 401, 회원이면 403으로 대시보드 조회를 막는다")
    void requiresAdmin() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mvc.perform(get(URL).with(user("회원").roles("MEMBER"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("화면이 보낸 시각을 쓰지 않고 빈 카드와 목록의 칸을 유지한다")
    void empty() throws Exception {
        mvc.perform(get(URL).param("asOf", "2027-01-01T00:00:00+09:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.asOf").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.requestedCount").value(0))
                .andExpect(jsonPath("$.data.oldestRequestedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.todayCount").value(0))
                .andExpect(jsonPath("$.data.overdueDepositCount").value(0))
                .andExpect(jsonPath("$.data.balanceDueSoonCount").value(0))
                .andExpect(jsonPath("$.data.cancelRequestedCount").value(0))
                .andExpect(jsonPath("$.data.oldestCancelRequestedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.refundPendingCount").value(0))
                .andExpect(jsonPath("$.data.requests", hasSize(0)))
                .andExpect(jsonPath("$.data.departures", hasSize(0)));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("한국 신청일 양끝은 상태와 경로에 관계없이 세고 미처리와 취소 요청은 각각 가장 이른 시각을 보낸다")
    void requests() throws Exception {
        reserve(1, "CONFIRMED", "PAID", "11-30 23:59:59");
        reserve(2, "REQUESTED", "UNPAID", "12-01 00:00:00");
        reserve(3, "REQUESTED", "PAID", "11-30 23:59:59");
        reserve(4, "CANCEL_REQUESTED", "PAID", "12-01 00:00:01");
        reserve(5, "CANCEL_REQUESTED", "UNPAID", "11-30 10:00:00");
        reserve(6, "CANCELLED", "REFUNDED", "12-01 23:59:59");
        reserve(7, "REJECTED", "UNPAID", "12-02 00:00:00");
        reserve(8, "CANCELLED", "REFUNDED", "11-29 10:00:00");
        jdbc.update("update reservation set channel = 'PHONE' where id = 6");
        jdbc.update("update reservation set cancel_requested_at = '2026-12-01 11:00+09' where id = 4");
        jdbc.update("update reservation set cancel_requested_at = '2026-12-01 09:00+09' where id = 5");
        jdbc.update("update reservation set cancel_requested_at = '2026-11-30 08:00+09' where id = 8");
        mvc.perform(get(URL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.todayCount").value(3))
                .andExpect(jsonPath("$.data.requestedCount").value(2))
                .andExpect(jsonPath("$.data.oldestRequestedAt").value("2026-11-30T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.cancelRequestedCount").value(2))
                .andExpect(jsonPath("$.data.oldestCancelRequestedAt").value("2026-12-01T09:00:00+09:00"))
                .andExpect(jsonPath("$.data.requests[*].id", contains(3, 2)))
                .andExpect(jsonPath("$.data.requests[0].requestedAt").value("2026-11-30T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.requests[0].productName").value("시험 여행"))
                .andExpect(jsonPath("$.data.requests[0].bookerName").value("김이음"))
                .andExpect(jsonPath("$.data.requests[0].paxAdult").value(2))
                .andExpect(jsonPath("$.data.requests[0].paxChild").value(0))
                .andExpect(jsonPath("$.data.requests[0].paxInfant").value(1))
                .andExpect(jsonPath("$.data.requests[0].paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.requests[0].bookerPhone").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.requests[0].bookerEmail").doesNotHaveJsonPath());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("입금 기한이 지난 예약접수·확정만 센다. 기한과 같거나 취소요청·종료·입금한 건은 제외한다")
    void overdue() throws Exception {
        reserve(1, "REQUESTED", "UNPAID", "11-30 10:00");
        reserve(2, "CONFIRMED", "UNPAID", "11-30 10:00");
        reserve(3, "CANCEL_REQUESTED", "UNPAID", "11-30 10:00");
        reserve(4, "CANCELLED", "UNPAID", "11-30 10:00");
        reserve(5, "REQUESTED", "PAID", "11-30 10:00");
        reserve(6, "REJECTED", "UNPAID", "11-30 10:00");
        reserve(7, "COMPLETED", "UNPAID", "11-30 10:00");
        reserve(8, "CONFIRMED", "DEPOSIT_PAID", "11-30 10:00");
        // 기한 경과 카드에는 자동 해제의 첫 입금액 조건이 없다.
        jdbc.update("update reservation set total_amount = 0, deposit_amount = 0 where id = 2");
        mvc.perform(get(URL)).andExpect(jsonPath("$.data.overdueDepositCount").value(0));
        jdbc.update("update reservation set deposit_due_at = '2026-12-01 11:59:59+09'");
        mvc.perform(get(URL)).andExpect(jsonPath("$.data.overdueDepositCount").value(2));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("잔금은 지난 기한과 7일째 끝까지 센다. 전액 방식 일부 입금은 첫 기한을 쓴다")
    void balanceDue() throws Exception {
        reserve(1, "REQUESTED", "DEPOSIT_PAID", "11-20 10:00");
        reserve(2, "CONFIRMED", "DEPOSIT_PAID", "11-20 10:00");
        reserve(3, "CONFIRMED", "DEPOSIT_PAID", "11-20 10:00");
        reserve(4, "REQUESTED", "DEPOSIT_PAID", "11-20 10:00");
        reserve(5, "CANCEL_REQUESTED", "DEPOSIT_PAID", "11-20 10:00");
        reserve(6, "CANCELLED", "DEPOSIT_PAID", "11-20 10:00");
        reserve(7, "CONFIRMED", "PAID", "11-20 10:00");
        reserve(8, "CONFIRMED", "UNPAID", "11-20 10:00");
        reserve(9, "REJECTED", "DEPOSIT_PAID", "11-20 10:00");
        reserve(10, "COMPLETED", "DEPOSIT_PAID", "11-20 10:00");
        jdbc.update("update reservation set deposit_due_at = '2026-11-22 23:59:59+09'");
        jdbc.update("""
                update reservation set payment_plan = 'DEPOSIT', balance_due_at = '2026-12-08 23:59:59+09'
                where id <> 4
                """);
        jdbc.update("update reservation set balance_due_at = '2026-12-09 00:00+09' where id = 2");
        jdbc.update("update reservation set balance_due_at = '2026-11-30 23:59:59+09' where id = 3");
        mvc.perform(get(URL)).andExpect(jsonPath("$.data.balanceDueSoonCount").value(3));
        jdbc.update("update reservation set deposit_due_at = '2026-12-09 00:00+09' where id = 4");
        mvc.perform(get(URL)).andExpect(jsonPath("$.data.balanceDueSoonCount").value(2));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("환불 기록 수와 무관하게 결제상태가 환불대기인 예약을 한 번씩 센다")
    void refunds() throws Exception {
        reserve(1, "CANCELLED", "REFUND_PENDING", "11-30 10:00");
        reserve(2, "REJECTED", "REFUND_PENDING", "11-30 10:00");
        reserve(3, "CANCELLED", "REFUNDED", "11-30 10:00");
        jdbc.update("""
                insert into refund (reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status)
                values (1, 'CUSTOMER', 1000, 0, 1000, 'PENDING'), (1, 'ETC', 500, 0, 500, 'PENDING')
                """);
        mvc.perform(get(URL)).andExpect(jsonPath("$.data.refundPendingCount").value(2));
        jdbc.update("update reservation set payment_status = 'REFUNDED' where id = 2");
        mvc.perform(get(URL)).andExpect(jsonPath("$.data.refundPendingCount").value(1));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("오늘부터 30일째까지 준비·모객중·출발확정·예약마감을 보이고 행사취소·출발완료는 제외한다")
    void departures() throws Exception {
        departure(2, "2026-11-30", "OPEN");
        departure(3, "2026-12-31", "CLOSED");
        departure(4, "2026-12-01", "OPEN");
        departure(5, "2026-12-02", "READY");
        departure(6, "2026-12-03", "GUARANTEED");
        departure(7, "2026-12-04", "CANCELLED");
        departure(8, "2026-12-05", "DEPARTED");
        jdbc.update("update travel_departure set max_pax = null where id = 4");
        mvc.perform(get(URL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departures[*].id", contains(4, 5, 6, 3)))
                .andExpect(jsonPath("$.data.departures[0].departureDate").value("2026-12-01"))
                .andExpect(jsonPath("$.data.departures[0].status").value("OPEN"))
                .andExpect(jsonPath("$.data.departures[0].maxPax").value(nullValue()))
                .andExpect(jsonPath("$.data.departures[1].maxPax").value(20))
                .andExpect(jsonPath("$.data.departures[1].minPax").value(4))
                .andExpect(jsonPath("$.data.departures[1].reservedPax").value(3));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("같은 시각과 날짜는 ID 오름차순 10건씩만 보이고 미처리 총건수는 그대로 보낸다")
    void limits() throws Exception {
        for (int id = 12; id >= 2; id--) {
            reserve(id, "REQUESTED", "UNPAID", "12-01 09:00");
            departure(id, "2026-12-20", "OPEN");
        }
        mvc.perform(get(URL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requestedCount").value(11))
                .andExpect(jsonPath("$.data.requests[*].id", contains(2, 3, 4, 5, 6, 7, 8, 9, 10, 11)))
                .andExpect(jsonPath("$.data.departures[*].id", contains(2, 3, 4, 5, 6, 7, 8, 9, 10, 11)));
    }

    /** 첫 입금 기한이 기준 시각과 같은 예약을 넣는다. */
    private void reserve(int id, String status, String payment, String requested) {
        jdbc.update("""
                insert into reservation (id, reservation_no, departure_id, product_id, channel, payment_plan,
                    booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant,
                    total_amount, deposit_amount, deposit_due_at, status, payment_status, requested_at)
                values (?, ?, 1, 1, 'WEB', 'FULL', '김이음', '01011112222', 'test@example.test', 2, 0, 1,
                    10000, 10000, '2026-12-01 12:00+09', ?, ?, cast(? as timestamptz))
                """, id, "IE-261201-" + id, status, payment, "2026-" + requested + "+09");
    }

    /** 출발일과 상태를 정해 시험용 출발건을 넣는다. */
    private void departure(int id, String date, String status) {
        jdbc.update("""
                insert into travel_departure (id, product_id, departure_date, return_date, min_pax, max_pax,
                    reserved_pax, status)
                values (?, 1, cast(? as date), cast(? as date), 4, 20, 3, ?)
                """, id, date, date, status);
    }
}
