package com.ieumtour.product;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * C-04 출발건의 예약 인원·최소 인원(#407). 시계 2026-12-01 12:00.
 * 예약 픽스처: 1011번에 홈페이지 예약접수 7101(성인 2·유아 1)·7105(성인 1), 이메일 취소요청 7103, 카카오 취소완료 7104.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ProductDepartureBookedApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    /** 상품 101의 2026-12 출발건(1001, 1019, 1015, 1013, 1014, 1011, 1010, 1012 순)을 읽는다. */
    ResultActions december() throws Exception {
        return mockMvc.perform(get("/api/products/101/departures?month=2026-12")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("홈페이지 신청의 활성 예약 여행자(유아 포함)만 세고, 다른 경로·취소완료는 빼며, 예약이 없으면 0")
    void countsWebActiveTravelers() throws Exception {
        december()
                .andExpect(jsonPath("$.data[*].bookedTravelers", contains(0, 0, 0, 0, 0, 4, 0, 0)))
                .andExpect(jsonPath("$.data[*].minPax", contains(6, 6, 6, 6, 6, 6, 6, 6)))
                // 좌석 수와 따로 센다 — 1011번은 픽스처의 예약 인원 5로 남은 자리 15
                .andExpect(jsonPath("$.data[5].remainingPax").value(15));
    }

    @Test
    @DisplayName("예약확정·취소요청·여행완료는 세고, 취소완료·예약불가는 세지 않는다")
    void countsByStatus() throws Exception {
        jdbcTemplate.update("update reservation set channel = 'WEB' where id in (7103, 7104)");
        jdbcTemplate.update("update reservation set status = 'CONFIRMED' where id = 7101");   // 3명
        jdbcTemplate.update("update reservation set status = 'COMPLETED' where id = 7105");   // 1명
        // 7103 취소요청 1명은 센다, 7104 취소완료 1명은 뺀다
        december().andExpect(jsonPath("$.data[5].bookedTravelers").value(5));

        jdbcTemplate.update("update reservation set status = 'REJECTED' where id = 7101");
        december().andExpect(jsonPath("$.data[5].bookedTravelers").value(2));
    }
}
