package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
@WithLoginAdmin(id = 9002)
class AdminProductUpdateApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("자기 상품코드로 기본정보를 수정하면 작성 기록과 상세·이미지·일정·출발건을 보존한다")
    void updateBasicInfo() throws Exception {
        jdbc.update("update travel_product set created_by = 9001, updated_by = 9001 where id = 101");
        var before = preservedData(101);
        Timestamp previousUpdate = updatedAt(101);

        save(101, request("JJ-101", "ON_SALE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(101))
                .andExpect(jsonPath("$.data.productCode").value("JJ-101"))
                .andExpect(jsonPath("$.data.name").value("제주 상품 수정 시험"))
                .andExpect(jsonPath("$.data.status").value("ON_SALE"))
                .andExpect(jsonPath("$.data.visible").value(true));

        assertThat(preservedData(101)).isEqualTo(before);
        assertThat(jdbc.queryForMap("select updated_by, display_order from travel_product where id = 101"))
                .containsEntry("updated_by", 9002L)
                .containsEntry("display_order", 7);
        assertThat(updatedAt(101)).isAfter(previousUpdate);

        mockMvc.perform(get("/api/products").param("q", "JJ-101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].name", contains("제주 상품 수정 시험")));
        mockMvc.perform(get("/api/products/101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("제주 상품 수정 시험"))
                .andExpect(jsonPath("$.data.summary").value(nullValue()))
                .andExpect(jsonPath("$.data.countryRegion").value(nullValue()));
    }

    @Test
    @DisplayName("숨긴 상품도 관리자가 현재 판매상태에서 기본정보를 수정할 수 있다")
    void updateHiddenProduct() throws Exception {
        save(104, request("JJ-104", "ON_SALE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(104))
                .andExpect(jsonPath("$.data.visible").value(true));
    }

    @Test
    @DisplayName("없는 상품의 수정은 404를 돌려준다")
    void missingProduct() throws Exception {
        save(Long.MAX_VALUE, request("A11-MISSING", "ON_SALE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("다른 상품의 코드를 쓰면 409를 돌려준다")
    void duplicateProductCode() throws Exception {
        save(101, request("HS-102", "ON_SALE"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_CODE_DUPLICATE"));
        assertThat(jdbc.queryForObject("select product_code from travel_product where id = 101", String.class))
                .isEqualTo("JJ-101");
    }

    @Test
    @DisplayName("상품 수정 본문에서 상품코드가 비면 상품코드 칸 오류를 돌려준다")
    void invalidProductCodeInUpdateBody() throws Exception {
        save(101, request(" ", "ON_SALE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("productCode")));
    }

    @Test
    @DisplayName("수정 요청에 노출순서가 빠지면 저장하지 않고 노출순서 칸에 오류를 낸다")
    void displayOrderIsRequired() throws Exception {
        String body = JsonPath.parse(request("JJ-101", "ON_SALE")).delete("$.displayOrder").jsonString();

        save(101, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("displayOrder")));
    }

    @Test
    @DisplayName("기본 최대 인원을 비우는 수정은 저장하고, 다시 넣을 때 최소 인원보다 작으면 400이고 바꾸지 않는다")
    void clearMaxPax() throws Exception {
        String cleared = JsonPath.parse(request("JJ-105", "DRAFT")).set("$.defaultMaxPax", null).jsonString();
        save(105, cleared).andExpect(status().isOk());
        assertThat(jdbc.queryForMap("select default_min_pax, default_max_pax from travel_product where id = 105"))
                .containsEntry("default_min_pax", 6)
                .containsEntry("default_max_pax", null);
        mockMvc.perform(get("/api/admin/products/105"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.defaultMaxPax").value(nullValue()));

        String tooSmall = JsonPath.parse(request("JJ-105", "DRAFT")).set("$.defaultMaxPax", 5).jsonString();
        save(105, tooSmall)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("defaultMaxPax")));
        assertThat(jdbc.queryForObject("select default_max_pax from travel_product where id = 105", Integer.class))
                .isNull();
    }

    @Test
    @DisplayName("판매상태를 바꾸는 요청은 첫 주 기본정보 수정 범위에서 저장하지 않는다")
    void preserveStatus() throws Exception {
        save(101, request("JJ-101", "STOPPED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
        assertThat(jdbc.queryForObject("select status from travel_product where id = 101", String.class))
                .isEqualTo("ON_SALE");
    }

    @Test
    @Transactional
    @DisplayName("보관한 상품은 같은 판매상태를 보내도 기본정보를 고칠 수 없다")
    void archived() throws Exception {
        jdbc.update("update travel_product set status = 'ARCHIVED' where id = 101");
        save(101, request("JJ-101", "ARCHIVED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
    }

    /** 로그인한 관리자의 CSRF 헤더를 포함해 상품 수정 요청을 보낸다. */
    private ResultActions save(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, put("/api/admin/products/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** 수정 전후에 보존해야 하는 작성 기록과 관련 데이터를 읽는다. */
    private Map<String, Object> preservedData(long id) {
        return jdbc.queryForMap("""
                select created_by, created_at, highlights_html, detail_html, included_html, excluded_html,
                    notice_html, cancel_policy_html,
                    (select count(*) from product_image where product_id = p.id) as image_count,
                    (select count(*) from product_itinerary where product_id = p.id) as itinerary_count,
                    (select count(*) from travel_departure where product_id = p.id) as departure_count
                from travel_product p where p.id = ?
                """, id);
    }

    /** 특정 상품의 최종 수정 시각을 읽는다. */
    private Timestamp updatedAt(long id) {
        return jdbc.queryForObject("select updated_at from travel_product where id = ?", Timestamp.class, id);
    }

    /** A-11 수정 폼의 요청을 만든다. 한 줄 소개와 지역 설명은 비운다. */
    static String request(String productCode, String status) {
        return """
                {
                  "productCode": "%s",
                  "name": "제주 상품 수정 시험",
                  "summary": null,
                  "categoryId": 11,
                  "productType": "PACKAGE",
                  "regionType": "DOMESTIC",
                  "countryRegion": null,
                  "nights": 2,
                  "days": 3,
                  "defaultMinPax": 6,
                  "defaultMaxPax": 20,
                  "depositType": "RATE",
                  "depositRate": 25,
                  "balanceDueDays": 14,
                  "status": "%s",
                  "visible": true,
                  "displayOrder": 7
                }
                """.formatted(productCode, status);
    }
}
