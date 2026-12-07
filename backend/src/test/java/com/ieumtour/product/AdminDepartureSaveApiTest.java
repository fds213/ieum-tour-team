package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import java.util.List;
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

/** 출발일 등록(A-21, POST /api/admin/departures). 출발건을 만들므로 시험마다 데이터를 새로 넣고 지운다. 시계 2026-12-01 12:00. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureSaveApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    /** 올바른 등록 요청: 상품 101, 12-20 출발, 네이버 몫 4, 성인은 정가 있음(할인), 아동은 정가 없음. */
    static final String VALID = """
            {
              "productId": 101,
              "departureCode": "JJ-1220",
              "departureDate": "2026-12-20",
              "returnDate": "2026-12-22",
              "startTime": null,
              "departurePlace": "김포공항",
              "flightInfo": null,
              "minPax": 6,
              "maxPax": 20,
              "naverQuota": 4,
              "bookingDeadline": "2026-12-18T18:00:00+09:00",
              "adminNote": null,
              "prices": [
                { "ageType": "ADULT", "price": 489000, "listPrice": 529000, "ageRuleText": "만 12세 이상" },
                { "ageType": "CHILD", "price": 459000, "listPrice": null, "ageRuleText": null }
              ]
            }
            """;

    /** 본문을 POST로 보낸다. */
    ResultActions create(String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, post("/api/admin/departures")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** VALID에서 칸 하나(path)만 value로 바꾼 본문. */
    static String with(String path, Object value) {
        return JsonPath.parse(VALID).set(path, value).jsonString();
    }

    /** 출발건 수(한꺼번에 저장·취소되는지 보려고). */
    int departureCount() {
        return jdbcTemplate.queryForObject("select count(*) from travel_departure", Integer.class);
    }

    @Test
    @DisplayName("등록하면 준비중·예약 0으로 만들고, 네이버 몫·정가·등록한 관리자를 저장한다")
    void create() throws Exception {
        String response = create(VALID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(response, "$.data.id")).longValue();

        mockMvc.perform(get("/api/admin/departures/" + id))
                .andExpect(jsonPath("$.data.status").value("READY"))
                .andExpect(jsonPath("$.data.reservedPax").value(0))
                .andExpect(jsonPath("$.data.naverQuota").value(4))
                .andExpect(jsonPath("$.data.bookingDeadline").value("2026-12-18T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.prices[*].ageType", contains("ADULT", "CHILD")))
                .andExpect(jsonPath("$.data.prices[0].listPrice").value(529000))
                .andExpect(jsonPath("$.data.prices[1].listPrice").doesNotExist());

        // @WithLoginAdmin 기본 관리자 번호가 created_by에 들어간다
        assertThat(jdbcTemplate.queryForObject(
                "select created_by from travel_departure where id = ?", Long.class, id)).isEqualTo(9001L);
    }

    @Test
    @DisplayName("마감일시·네이버 몫을 비우면 출발 3일 전 23:59:59(한국 시간)와 0으로 채운다")
    void defaults() throws Exception {
        String body = JsonPath.parse(VALID)
                .set("$.bookingDeadline", null)
                .delete("$.naverQuota")
                .jsonString();
        String response = create(body).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(response, "$.data.id")).longValue();

        mockMvc.perform(get("/api/admin/departures/" + id))
                .andExpect(jsonPath("$.data.bookingDeadline").value("2026-12-17T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.naverQuota").value(0));
    }

    @Test
    @DisplayName("칸끼리 맞지 않으면 400 INVALID_INPUT과 그 칸 이름, 출발건은 늘지 않는다")
    void invalid() throws Exception {
        Object[][] cases = {
                // 바꿀 칸, 값, 오류 칸
                {"$.productId", null, "productId"},
                {"$.returnDate", "2026-12-19", "returnDate"},       // 귀국일 < 출발일
                {"$.departureDate", "2026-11-30", "departureDate"}, // 지난 날짜(시계 12-01)
                {"$.maxPax", 5, "maxPax"},                          // 최소 6 > 최대 5
                {"$.naverQuota", 21, "naverQuota"},                 // 정원 20보다 큼
                {"$.bookingDeadline", "2026-12-20T00:00:00+09:00", "bookingDeadline"}, // 출발일 0시와 같음
                {"$.prices[0].ageType", "INFANT", "prices"},        // 성인 없음
                {"$.prices[1].ageType", "ADULT", "prices"},         // 성인 둘
                {"$.prices[0].listPrice", 489000, "prices[0].listPrice"}, // 정가 = 판매가
        };
        int before = departureCount();
        for (Object[] c : cases) {
            create(with((String) c[0], c[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(c[2])));
        }
        assertThat(departureCount()).isEqualTo(before);
    }

    @Test
    @DisplayName("한 칸만 보고 알 수 있는 잘못(필수 칸 빠짐·음수 가격·빈 가격 목록·가격 목록의 빈 칸)도 400")
    void invalidField() throws Exception {
        create(JsonPath.parse(VALID).delete("$.minPax").jsonString()).andExpect(status().isBadRequest());
        create(with("$.prices[0].price", -1)).andExpect(status().isBadRequest());
        create(with("$.prices", List.of())).andExpect(status().isBadRequest());
        create(with("$.prices", Arrays.asList((Object) null)))   // [null] — @Valid만으로는 건너뛰어 500이 났다(PR #109 리뷰)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("없는 상품이면 404 PRODUCT_NOT_FOUND")
    void productNotFound() throws Exception {
        create(with("$.productId", 999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        create(VALID).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 403이고 출발건은 늘지 않는다")
    void customer() throws Exception {
        int before = departureCount();
        create(VALID).andExpect(status().isForbidden());
        assertThat(departureCount()).isEqualTo(before);
    }
}
