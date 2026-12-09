package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
class AdminProductRegistrationApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("실제로 로그인한 관리자가 등록한 판매중·노출 상품이 고객 목록과 상세에 보인다")
    void registerAndReadAsCustomer() throws Exception {
        var session = login(mockMvc, "test-super2");
        String response = mockMvc.perform(withCsrf(mockMvc, post("/api/admin/products").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("A11-NEW-001", 11))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.productCode").value("A11-NEW-001"))
                .andExpect(jsonPath("$.data.name").value("제주 상품 등록 시험"))
                .andExpect(jsonPath("$.data.status").value("ON_SALE"))
                .andExpect(jsonPath("$.data.visible").value(true))
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(response, "$.data.id");

        var saved = jdbc.queryForMap(
                "select created_by, updated_by, display_order from travel_product where id = ?", id.longValue());
        assertThat(saved).containsEntry("created_by", 9002L)
                .containsEntry("updated_by", 9002L)
                .containsEntry("display_order", 0);

        mockMvc.perform(get("/api/products").param("q", "A11-NEW-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(id.intValue())));
        mockMvc.perform(get("/api/products/{id}", id.longValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("제주 상품 등록 시험"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("빈 상품코드는 400과 입력칸 이름을 돌려준다")
    void invalidProductCode() throws Exception {
        mockMvc.perform(withCsrf(mockMvc, post("/api/admin/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(" ", 11))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("productCode")));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("이미 등록된 상품코드는 409를 돌려준다")
    void duplicateProductCode() throws Exception {
        mockMvc.perform(withCsrf(mockMvc, post("/api/admin/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("JJ-101", 11))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_CODE_DUPLICATE"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("기본 최대 인원을 비우면 인원 제한 없는 상품으로 저장하고 편집 조회에 null로 돌려준다")
    void registerWithoutMaxPax() throws Exception {
        String body = JsonPath.parse(request("A11-NO-MAX-001", 11)).set("$.defaultMaxPax", null).jsonString();
        String response = mockMvc.perform(withCsrf(mockMvc, post("/api/admin/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(response, "$.data.id");

        assertThat(jdbc.queryForMap("select default_min_pax, default_max_pax from travel_product where id = ?",
                id.longValue()))
                .containsEntry("default_min_pax", 6)
                .containsEntry("default_max_pax", null);
        mockMvc.perform(get("/api/admin/products/{id}", id.longValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.defaultMinPax").value(6))
                .andExpect(jsonPath("$.data.defaultMaxPax").value(nullValue()));
    }

    @WithLoginAdmin
    @ParameterizedTest(name = "{0} 입력 오류에 입력칸 이름이 포함된다")
    @CsvSource(value = {"categoryId, 999", "defaultMaxPax, 5", "defaultMaxPax, 0", "depositAmount, NONE"},
            nullValues = "NONE")
    void invalidRegistrationField(String field, Integer value) throws Exception {
        String invalidRequest = JsonPath.parse(request("A11-INVALID-001", 11))
                .set("$." + field, value)
                .jsonString();

        mockMvc.perform(withCsrf(mockMvc, post("/api/admin/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(field)));
    }

    /** 노출순서를 생략한 제주 2박 3일 상품 등록 요청을 만든다. */
    private static String request(String productCode, long categoryId) {
        return """
                {
                  "productCode": "%s",
                  "name": "제주 상품 등록 시험",
                  "categoryId": %d,
                  "productType": "PACKAGE",
                  "regionType": "DOMESTIC",
                  "nights": 2,
                  "days": 3,
                  "defaultMinPax": 6,
                  "defaultMaxPax": 20,
                  "depositType": "FIXED",
                  "depositAmount": 100000,
                  "balanceDueDays": 14,
                  "status": "ON_SALE",
                  "visible": true
                }
                """.formatted(productCode, categoryId);
    }
}
