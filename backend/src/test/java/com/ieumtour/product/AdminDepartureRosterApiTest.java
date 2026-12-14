package com.ieumtour.product;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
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
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** 출발건 상세·명단(A-23): 명단·합계(/roster)와 예약 목록(/reservations). 출발건 1019에 예약 다섯(활성 셋). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/product/roster-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureRosterApiTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("명단은 취소완료·예약불가를 뺀 여행자 전체를 신청 시각 → 예약 번호 → 여행자 번호 순으로, 다른 출발건 여행자는 넣지 않는다")
    void travelers() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.departureId").value(1019))
                .andExpect(jsonPath("$.data.travelers[*].name", contains("김이음", "김하늘", "정요청", "이바다", "이솔")))
                .andExpect(jsonPath("$.data.travelers[4].reservationId").value(8003))
                .andExpect(jsonPath("$.data.travelers[4].reservationNo").value("IE-261126-ROSTA3"))
                .andExpect(jsonPath("$.data.travelers[4].ageType").value("CHILD"))
                .andExpect(jsonPath("$.data.travelers[4].birthDate").value("2018-05-05"))
                .andExpect(jsonPath("$.data.travelers[4].gender").value("FEMALE"))
                .andExpect(jsonPath("$.data.travelers[0].phone").doesNotExist());
    }

    @Test
    @DisplayName("합계는 활성 예약 셋만 한 번씩 더한다 — 여행자가 둘인 예약의 총액도 한 번")
    void summary() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(jsonPath("$.data.summary.reservationCount").value(3))
                .andExpect(jsonPath("$.data.summary.travelerCount").value(5))
                .andExpect(jsonPath("$.data.summary.totalAmount").value(2_026_000));
    }

    @Test
    @DisplayName("받은 돈은 정정한 입금을 빼고 추가요금을 포함한다 — 여행자 둘·입금 둘인 예약도 한 번씩, 취소 예약·다른 출발건 입금은 합계에 없다")
    void paidSummary() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(jsonPath("$.data.summary.paidAmount").value(205_000))
                .andExpect(jsonPath("$.data.summary.extraPaidAmount").value(5_000));
    }

    @Test
    @DisplayName("예약 줄마다 받은 돈·추가요금 — 정정분은 빠지고, 취소 예약의 지난 입금은 그 줄에 남고, 입금이 없으면 0")
    void paidPerReservation() throws Exception {
        // 순서 8001, 8005, 8002, 8003, 8004
        mockMvc.perform(get("/api/admin/departures/1019/reservations"))
                .andExpect(jsonPath("$.data.content[*].paidAmount", contains(200_000, 0, 200_000, 5_000, 0)))
                .andExpect(jsonPath("$.data.content[*].extraPaidAmount", contains(0, 0, 0, 5_000, 0)));
    }

    @Test
    @DisplayName("예약이 없는 출발건은 빈 명단과 0 합계, 없는 출발건은 두 주소 모두 404 DEPARTURE_NOT_FOUND")
    void emptyAndNotFound() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1013/roster"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.travelers").isEmpty())
                .andExpect(jsonPath("$.data.summary.reservationCount").value(0))
                .andExpect(jsonPath("$.data.summary.travelerCount").value(0))
                .andExpect(jsonPath("$.data.summary.totalAmount").value(0))
                .andExpect(jsonPath("$.data.summary.paidAmount").value(0));
        mockMvc.perform(get("/api/admin/departures/1013/reservations"))
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.page.totalElements").value(0));
        mockMvc.perform(get("/api/admin/departures/999999/roster"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
        mockMvc.perform(get("/api/admin/departures/999999/reservations"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @Test
    @DisplayName("예약 목록은 취소완료·예약불가까지 신청 시각 → 번호 순으로 담고, 예약자 휴대폰은 가린다")
    void reservations() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/reservations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(8001, 8005, 8002, 8003, 8004)))
                .andExpect(jsonPath("$.data.content[0].reservationNo").value("IE-261124-ROSTA1"))
                .andExpect(jsonPath("$.data.content[0].requestedAt").value("2026-11-24T10:00:12+09:00"))
                .andExpect(jsonPath("$.data.content[0].bookerName").value("김이음"))
                .andExpect(jsonPath("$.data.content[0].bookerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.data.content[3].bookerPhone").value("010-****-9012"))
                .andExpect(jsonPath("$.data.content[0].paxAdult").value(2))
                .andExpect(jsonPath("$.data.content[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.content[0].paymentStatus").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.content[0].totalAmount").value(978000))
                .andExpect(jsonPath("$.data.content[0].bookerEmail").doesNotExist())
                .andExpect(jsonPath("$.data.page.size").value(20))
                .andExpect(jsonPath("$.data.page.totalElements").value(5));
    }

    @Test
    @DisplayName("둘째 쪽을 불러도 그 쪽 예약만 바뀌고, 명단·합계는 출발건 전체 그대로다")
    void secondPage() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("page", "1").param("size", "2"))
                .andExpect(jsonPath("$.data.content[*].id", contains(8002, 8003)))
                .andExpect(jsonPath("$.data.page.number").value(1))
                .andExpect(jsonPath("$.data.page.totalElements").value(5))
                .andExpect(jsonPath("$.data.page.totalPages").value(3));
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(jsonPath("$.data.travelers.length()").value(5))
                .andExpect(jsonPath("$.data.summary.reservationCount").value(3));
    }

    @Test
    @DisplayName("sort를 보내거나 size가 100을 넘거나 page가 음수면 400 INVALID_INPUT")
    void invalidPaging() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("sort", "requestedAt,desc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("sort")));
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 두 주소 모두 401")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/departures/1019/reservations")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 두 주소 모두 403")
    void customer() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/departures/1019/reservations")).andExpect(status().isForbidden());
    }
}
