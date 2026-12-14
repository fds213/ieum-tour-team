package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.dto.AdminProductStatusRequest;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.service.AdminProductService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminProductStatusApiTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminProductService service;
    @Autowired TransactionTemplate tx;

    /** 화면이 본 상태와 바꿀 상태를 보낸다. */
    private ResultActions change(long id, String from, String to) throws Exception {
        return mvc.perform(withCsrf(mvc, patch("/api/admin/products/{id}/status", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromStatus":"%s","status":"%s"}
                        """.formatted(from, to))));
    }

    /** 상품 101의 실제 저장 상태를 확인한다. */
    private String current() {
        return jdbc.queryForObject("select status from travel_product where id = 101", String.class);
    }

    @Test
    @DisplayName("네 상태의 16가지 조합에서 7가지만 저장되고 나머지 9가지는 409와 함께 원래 상태를 유지한다")
    void transitions() throws Exception {
        var allowed = List.of("DRAFT-ON_SALE", "DRAFT-ARCHIVED", "ON_SALE-STOPPED", "ON_SALE-ARCHIVED",
                "STOPPED-ON_SALE", "STOPPED-ARCHIVED", "ARCHIVED-STOPPED");
        for (ProductStatus from : ProductStatus.values()) {
            for (ProductStatus to : ProductStatus.values()) {
                jdbc.update("update travel_product set status = ? where id = 101", from.name());
                var result = change(101, from.name(), to.name());
                if (allowed.contains(from + "-" + to)) {
                    result.andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                            .andExpect(jsonPath("$.data").doesNotExist());
                    assertThat(current()).isEqualTo(to.name());
                } else {
                    result.andExpect(status().isConflict())
                            .andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
                    assertThat(current()).isEqualTo(from.name());
                }
            }
        }
    }

    @Test
    @DisplayName("화면에서 본 상태가 달라졌으면 지금도 가능한 변경이라도 거절한다")
    void stale() throws Exception {
        change(101, "DRAFT", "ARCHIVED").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
        assertThat(current()).isEqualTo("ON_SALE");
    }

    @Test
    @DisplayName("보관하면 수정 기록이 바뀌고 고객에게 숨겨지며 상세내용과 일정을 지울 수 없다")
    void archive() throws Exception {
        change(101, "ON_SALE", "ARCHIVED").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("""
                select updated_by = 9001 and updated_at <> '2026-11-20 01:00:00+00' and visible
                from travel_product where id = 101
                """, Boolean.class)).isTrue();
        mvc.perform(get("/api/products/101")).andExpect(status().isNotFound());
        mvc.perform(withCsrf(mvc, put("/api/admin/products/101/detail").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"highlightsHtml":null,"detailHtml":null,"includedHtml":null,
                                 "excludedHtml":null,"noticeHtml":null,"cancelPolicyHtml":null}
                                """)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
        mvc.perform(withCsrf(mvc, put("/api/admin/products/101/itineraries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\":[]}")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
        mvc.perform(get("/api/admin/products/101")).andExpect(jsonPath("$.data.highlightsHtml").isNotEmpty());
        mvc.perform(get("/api/admin/products/101/itineraries")).andExpect(jsonPath("$.data.length()").value(2));
        assertThat(jdbc.queryForObject("select status from travel_departure where id = 1019", String.class))
                .isEqualTo("OPEN");
    }

    @Test
    @DisplayName("두 관리자가 동시에 판매중지와 보관을 요청하면 먼저 잠근 쪽만 성공한다")
    void concurrent() throws Throwable {
        new ProductWriteRace(tx, jdbc).run(
                () -> service.changeStatus(101,
                        new AdminProductStatusRequest(ProductStatus.ON_SALE, ProductStatus.STOPPED), 9002),
                () -> change(101, "ON_SALE", "ARCHIVED").andExpect(status().isConflict())
                        .andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS")));
        assertThat(current()).isEqualTo("STOPPED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/detail", "/itineraries"})
    @DisplayName("보관하는 사이에 들어온 기본정보·상세내용·일정 저장은 잠금을 기다렸다가 모두 거절된다")
    void saveDuringArchive(String path) throws Throwable {
        String body = switch (path) {
            case "/detail" -> """
                    {"highlightsHtml":null,"detailHtml":null,"includedHtml":null,
                     "excludedHtml":null,"noticeHtml":null,"cancelPolicyHtml":null}
                    """;
            case "/itineraries" -> "{\"days\":[]}";
            default -> AdminProductUpdateApiTest.request("JJ-101", "ON_SALE");
        };
        new ProductWriteRace(tx, jdbc).run(
                () -> service.changeStatus(101,
                        new AdminProductStatusRequest(ProductStatus.ON_SALE, ProductStatus.ARCHIVED), 9002),
                () -> mvc.perform(withCsrf(mvc, put("/api/admin/products/101" + path)
                                .contentType(MediaType.APPLICATION_JSON).content(body)))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS")));
        assertThat(current()).isEqualTo("ARCHIVED");
    }

    @Test
    @DisplayName("상태 누락·잘못된 값은 400, 없는 상품은 404다")
    void invalid() throws Exception {
        mvc.perform(withCsrf(mvc, patch("/api/admin/products/101/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"STOPPED\"}"))).andExpect(status().isBadRequest());
        change(101, "ON_SALE", "UNKNOWN").andExpect(status().isBadRequest());
        change(9999, "ON_SALE", "STOPPED").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인 전에는 판매상태를 바꿀 수 없다")
    void anonymous() throws Exception {
        change(101, "ON_SALE", "STOPPED").andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자가 아니면 403이고 상품은 그대로다")
    void customer() throws Exception {
        change(101, "ON_SALE", "STOPPED").andExpect(status().isForbidden());
        assertThat(current()).isEqualTo("ON_SALE");
    }
}
