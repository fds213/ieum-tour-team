package com.ieumtour.product;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * 관리자 출발일 관리 API(A-20·A-21, docs/api/product.md 3장). 데이터·시계는 {@link AdminProductApiTest}와 같다
 * (시계 2026-12-01 12:00 한국 시간). 읽기만 하므로 데이터는 클래스마다 한 번 넣는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
@WithLoginAdmin
class AdminDepartureApiTest {

    @Autowired
    MockMvc mockMvc;

    /** GET 을 보내고 200·success 를 확인한다. */
    ResultActions getOk(String url) throws Exception {
        return mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("한 달 치 출발건을 상태와 상관없이(준비중·예약마감 포함) 출발일 순으로 모두 돌려준다")
    void monthList() throws Exception {
        getOk("/api/admin/departures?productId=101&month=2026-12")
                .andExpect(jsonPath("$.data[*].id",
                        contains(1001, 1019, 1015, 1013, 1014, 1011, 1010, 1012, 1018)));
    }

    @Test
    @DisplayName("한 줄의 모양: 예약 인원·정원·남은 자리·예약 가능·성인 가격·항공편")
    void listItem() throws Exception {
        getOk("/api/admin/departures?productId=101&month=2026-12")
                .andExpect(jsonPath("$.data[5].id").value(1011))
                .andExpect(jsonPath("$.data[5].status").value("OPEN"))
                .andExpect(jsonPath("$.data[5].reservedPax").value(5))
                .andExpect(jsonPath("$.data[5].minPax").value(6))
                .andExpect(jsonPath("$.data[5].maxPax").value(20))
                .andExpect(jsonPath("$.data[5].remainingPax").value(15))
                .andExpect(jsonPath("$.data[5].bookable").value(true))
                .andExpect(jsonPath("$.data[5].adultPrice").value(500000))
                .andExpect(jsonPath("$.data[5].flightInfo").value("가는 편 07:30 김포 출발"))
                .andExpect(jsonPath("$.data[5].bookingDeadline").value(nullValue()));
    }

    @Test
    @DisplayName("정원이 차거나 넘친 출발건은 남은 자리 0, 예약 불가 — 상태 칸은 OPEN 그대로(자동 마감은 계산)")
    void fullDepartures() throws Exception {
        getOk("/api/admin/departures?productId=101&month=2026-12&status=OPEN")
                .andExpect(jsonPath("$.data[?(@.id == 1014)].remainingPax", contains(0)))
                .andExpect(jsonPath("$.data[?(@.id == 1014)].bookable", contains(false)))
                .andExpect(jsonPath("$.data[?(@.id == 1010)].remainingPax", contains(0)));
    }

    @Test
    @DisplayName("상태로 거를 수 있다 — 여러 개면 그중 하나")
    void statusFilter() throws Exception {
        getOk("/api/admin/departures?productId=101&month=2026-12&status=CLOSED&status=READY")
                .andExpect(jsonPath("$.data[*].id", contains(1013, 1018)));
    }

    @Test
    @DisplayName("출발일이 지난 출발건은 칸 값(OPEN)과 상관없이 DEPARTED로 보이고, DEPARTED로 거를 수 있다")
    void departed() throws Exception {
        getOk("/api/admin/departures?productId=101&month=2026-11")
                .andExpect(jsonPath("$.data[0].id").value(1016))
                .andExpect(jsonPath("$.data[0].status").value("DEPARTED"));
        getOk("/api/admin/departures?productId=101&month=2026-11&status=DEPARTED")
                .andExpect(jsonPath("$.data[*].id", contains(1016)));
        getOk("/api/admin/departures?productId=101&month=2026-11&status=OPEN")
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @DisplayName("없는 상품은 404 PRODUCT_NOT_FOUND")
    void productNotFound() throws Exception {
        mockMvc.perform(get("/api/admin/departures?productId=999&month=2026-12"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("상품 번호·달이 빠지거나 틀리면 400 INVALID_INPUT")
    void badRequest() throws Exception {
        for (String url : new String[] {
                "/api/admin/departures?month=2026-12",
                "/api/admin/departures?productId=101",
                "/api/admin/departures?productId=0&month=2026-12",
                "/api/admin/departures?productId=101&month=2026-13",
                "/api/admin/departures?productId=101&month=2026-12&status=HELLO"}) {
            mockMvc.perform(get(url))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("달이 네 자리 연도·두 자리 월이 아니면 DB 조회 전에 month 칸 오류를 돌려준다 (#114)")
    void rejectsInvalidMonth() throws Exception {
        for (String month : new String[] {"+10000-01", "-4713-01", "2026-1", "2026-13"}) {
            mockMvc.perform(get("/api/admin/departures").param("productId", "101").param("month", month))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("month")));
        }
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/admin/departures?productId=101&month=2026-12"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 403")
    void customer() throws Exception {
        mockMvc.perform(get("/api/admin/departures?productId=101&month=2026-12"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("출발건 하나: 상품 코드·이름, 인원, 가격은 성인·아동·유아 순")
    void one() throws Exception {
        getOk("/api/admin/departures/1011")
                .andExpect(jsonPath("$.data.id").value(1011))
                .andExpect(jsonPath("$.data.productId").value(101))
                .andExpect(jsonPath("$.data.productCode").value("JJ-101"))
                .andExpect(jsonPath("$.data.productName").value("제주 오름 3일"))
                .andExpect(jsonPath("$.data.departurePlace").value("김포"))
                .andExpect(jsonPath("$.data.reservedPax").value(5))
                .andExpect(jsonPath("$.data.remainingPax").value(15))
                .andExpect(jsonPath("$.data.bookable").value(true))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.prices[*].ageType", contains("ADULT", "CHILD", "INFANT")))
                .andExpect(jsonPath("$.data.prices[*].price", contains(500000, 450000, 50000)))
                .andExpect(jsonPath("$.data.createdAt").exists());
    }

    @Test
    @DisplayName("출발건 하나의 마감일시는 한국 시간(+09:00)으로 내보낸다")
    void oneDeadline() throws Exception {
        getOk("/api/admin/departures/1015")
                .andExpect(jsonPath("$.data.bookingDeadline").value("2026-12-01T09:00:00+09:00"))
                .andExpect(jsonPath("$.data.bookable").value(false));
    }

    @Test
    @DisplayName("없는 출발건은 404 DEPARTURE_NOT_FOUND, 번호가 0이거나 글자면 400 INVALID_INPUT")
    void oneNotFoundOrBad() throws Exception {
        mockMvc.perform(get("/api/admin/departures/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
        for (String url : new String[] {"/api/admin/departures/0", "/api/admin/departures/abc"}) {
            mockMvc.perform(get(url))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }
}
