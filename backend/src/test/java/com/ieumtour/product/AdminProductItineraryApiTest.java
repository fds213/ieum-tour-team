package com.ieumtour.product;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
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

/**
 * A-14 일차별 일정 (docs/api/product.md 「A-14 일정」). 시험마다 데이터를 새로 넣고 지운다.
 * 시험 데이터: product/itinerary-fixtures.sql(201 일정 셋, 202 일정 없음).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/itinerary-fixtures.sql"}, executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminProductItineraryApiTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("일정을 일차 순으로 읽고, 일정이 없는 준비중·숨김 상품은 빈 목록, 없는 상품은 404")
    void list() throws Exception {
        mockMvc.perform(get("/api/admin/products/201/itineraries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].dayNo", contains(1, 2, 3)))
                .andExpect(jsonPath("$.data[*].title", contains("김포 → 제주, 성산", "우도", "제주 → 김포")))
                .andExpect(jsonPath("$.data[0].contentHtml").value("<p>성산일출봉</p>"))
                .andExpect(jsonPath("$.data[0].mealDinner").value("흑돼지 구이"))
                .andExpect(jsonPath("$.data[1].hotel").doesNotExist());
        mockMvc.perform(get("/api/admin/products/202/itineraries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", empty()));
        mockMvc.perform(get("/api/admin/products/999/itineraries"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/admin/products/201/itineraries")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "MEMBER")
    @DisplayName("관리자가 아닌 사용자는 403")
    void notAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/products/201/itineraries")).andExpect(status().isForbidden());
    }
}
