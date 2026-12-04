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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 관리자 화면의 상품 API(docs/api/product.md 3장). 데이터·시계는 {@link ProductApiTest}와 같다.
 * 고객 API와 달리 숨김·준비중 상품과 숨긴 카테고리도 다룬다. 시험용 관리자로 로그인한 것으로 보고 부른다({@code @WithLoginAdmin}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/product/fixtures.sql", "/member/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
@WithLoginAdmin
class AdminProductApiTest {

    @Autowired
    MockMvc mockMvc;

    /** GET 을 보내고 200·success 를 확인한다. */
    ResultActions getOk(String url) throws Exception {
        return mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("모든 상품을 노출순서대로, 같으면 최근 등록(번호 큰 것) 먼저")
    void defaultList() throws Exception {
        getOk("/api/admin/products")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 103, 106, 105, 104)))
                .andExpect(jsonPath("$.data.page.totalElements").value(6));
    }

    @Test
    @DisplayName("한 줄의 모양: 카테고리 경로, 코드 값, 최저가·다음 출발일, 수정 시각(+09:00)")
    void listItem() throws Exception {
        getOk("/api/admin/products?q=JJ-101")
                .andExpect(jsonPath("$.data.content[0].categoryId").value(11))
                .andExpect(jsonPath("$.data.content[0].categoryPath").value("국내여행 › 제주"))
                .andExpect(jsonPath("$.data.content[0].productType").value("PACKAGE"))
                .andExpect(jsonPath("$.data.content[0].status").value("ON_SALE"))
                .andExpect(jsonPath("$.data.content[0].visible").value(true))
                .andExpect(jsonPath("$.data.content[0].displayOrder").value(2))
                .andExpect(jsonPath("$.data.content[0].minPrice").value(450000))
                .andExpect(jsonPath("$.data.content[0].nextDepartureDate").value("2026-12-02"))
                .andExpect(jsonPath("$.data.content[0].updatedAt").value("2026-11-20T10:00:00+09:00"));
        getOk("/api/admin/products?q=ZZ")
                .andExpect(jsonPath("$.data.content[0].categoryPath").value("체험"))
                .andExpect(jsonPath("$.data.content[0].minPrice").value(nullValue()));
    }

    @Test
    @DisplayName("최저가는 상품의 판매상태와 상관없이 출발건으로 계산한다 (준비중 상품도)")
    void minPriceIgnoresProductStatus() throws Exception {
        getOk("/api/admin/products?status=DRAFT")
                .andExpect(jsonPath("$.data.content[*].id", contains(105)))
                .andExpect(jsonPath("$.data.content[0].minPrice").value(330000));
    }

    @Test
    @DisplayName("검색 조건: q(상품명·코드), 숨긴 하위까지 포함한 카테고리, 판매상태 여럿, 노출")
    void filters() throws Exception {
        getOk("/api/admin/products?q=jj").andExpect(jsonPath("$.data.content[*].id", contains(101, 105, 104)));
        getOk("/api/admin/products?q=준비중").andExpect(jsonPath("$.data.content[*].id", contains(105)));
        getOk("/api/admin/products?categoryId=2").andExpect(jsonPath("$.data.content[*].id", contains(106)));
        getOk("/api/admin/products?status=DRAFT&status=ON_SALE&visible=true")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 103, 106, 105)));
        getOk("/api/admin/products?visible=false").andExpect(jsonPath("$.data.content[*].id", contains(104)));
    }

    @Test
    @DisplayName("정렬: 명세의 칸만 (sort=칸,방향)")
    void sort() throws Exception {
        getOk("/api/admin/products?sort=productCode,asc")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 104, 105, 106, 103)));
        mockMvc.perform(get("/api/admin/products?sort=minPrice,asc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("틀린 판매상태 값은 400")
    void badStatus() throws Exception {
        mockMvc.perform(get("/api/admin/products?status=SOLD"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("GET /api/admin/categories 는 숨긴 카테고리까지 2단계 나무로")
    void categories() throws Exception {
        getOk("/api/admin/categories")
                .andExpect(jsonPath("$.data[*].id", contains(1, 2, 3)))
                .andExpect(jsonPath("$.data[0].children[*].id", contains(12, 11, 13)))
                .andExpect(jsonPath("$.data[0].children[2].visible").value(false))
                .andExpect(jsonPath("$.data[1].visible").value(false))
                .andExpect(jsonPath("$.data[1].children[*].name", contains("일본")))
                .andExpect(jsonPath("$.data[1].displayOrder").value(2));
    }
}
