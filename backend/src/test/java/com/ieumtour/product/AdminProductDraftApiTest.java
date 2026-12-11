package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin(id = 9002)
class AdminProductDraftApiTest {

    private static final String URL = "/api/admin/product-drafts";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("빈 폼도 만들고, 저장 시각과 번호 순서로 목록을 조회한다")
    void saveAndList() throws Exception {
        long first = createDraft("{}");
        long second = createDraft("""
                {"productCode": "  DRAFT-ONLY  ", "name": "  임시저장 이름  ",
                 "categoryId": 11, "depositType": "FIXED"}
                """);
        long older = createDraft("{}");
        jdbc.update("update product_draft set updated_at = updated_at - interval '1 day' where id = ?", older);

        mockMvc.perform(get(URL).param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains((int) second, (int) first)))
                .andExpect(jsonPath("$.data.content[0].categoryPath").value("국내여행 › 제주"))
                .andExpect(jsonPath("$.data.page.totalElements").value(3));
        mockMvc.perform(get(URL + "/{id}", second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productCode").value("DRAFT-ONLY"))
                .andExpect(jsonPath("$.data.productId").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"name,asc", "id,asc", ""})
    @DisplayName("임시저장 목록에 정렬 값을 보내면 정렬 칸 오류를 돌려준다")
    void unsupportedSort(String sort) throws Exception {
        mockMvc.perform(get(URL).param("sort", sort))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("sort")));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않거나 관리자 권한이 없으면 임시저장 목록 접근을 거절한다")
    void requiresAdmin() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL).with(user("customer").roles("CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("없는 임시저장을 열면 404를 반환한다")
    void rejectsMissingDraft() throws Exception {
        mockMvc.perform(get(URL + "/{id}", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_NOT_FOUND"));
    }

    @ParameterizedTest
    @CsvSource({
            "productCode, \"1234567890123456789012345678901\"",
            "depositRate, 101", "status, \"CLOSED\"", "categoryId, 999999"
    })
    @DisplayName("저장 값이 유효하지 않으면 400과 해당 입력 칸을 반환한다")
    void rejectsInvalidDraftField(String field, String value) throws Exception {
        String body = "{\"%s\":%s}".formatted(field, value);
        mockMvc.perform(withCsrf(mockMvc, post(URL).contentType(MediaType.APPLICATION_JSON).content(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(field)));
    }

    /** HTTP로 임시저장을 만들고 발급한 번호를 꺼낸다. */
    private long createDraft(String body) throws Exception {
        String response = mockMvc.perform(withCsrf(mockMvc,
                post(URL).contentType(MediaType.APPLICATION_JSON).content(body))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedAt").value("2026-12-01T12:00:00+09:00"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.data.id")).longValue();
    }
}
