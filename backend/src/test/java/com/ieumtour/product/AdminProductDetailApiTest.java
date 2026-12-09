package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.dto.ProductDetailUpdateRequest;
import com.ieumtour.product.service.AdminProductService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A-12 상품 상세내용 저장 (docs/api/product.md 「A-12 상품 상세내용 수정」). 상품을 고치므로 시험마다 데이터를 새로 넣고 지운다.
 * 시험 데이터: product/fixtures.sql — 상품 101은 핵심 포인트만 있고, 그림 셋·일정 둘·출발건 여럿이 붙어 있다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminProductDetailApiTest {

    /** product/fixtures.sql 의 상품 101 수정 시각 */
    static final Instant FIXTURE_UPDATED_AT = Instant.parse("2026-11-20T01:00:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminProductService adminProductService;

    @Autowired
    TransactionTemplate tx;

    @Test
    @DisplayName("여섯 칸을 걸러 저장하고(스크립트·on… 속성 지우기, 앞뒤 빈칸 지우기, 빈 칸은 비우기) 수정자·수정 시각을 바꾼다")
    void save() throws Exception {
        Map<String, Object> before = preserved(101);

        saveDetail(101, """
                {
                  "highlightsHtml": "<p>오름</p><script>alert(1)</script>",
                  "detailHtml": "  <p>제주 동쪽 3일</p>  ",
                  "includedHtml": "<p onclick=\\"steal()\\">항공</p>",
                  "excludedHtml": "",
                  "noticeHtml": "   ",
                  "cancelPolicyHtml": null
                }""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(101))
                .andExpect(jsonPath("$.data.productCode").value("JJ-101"))
                .andExpect(jsonPath("$.data.name").value("제주 오름 3일"))
                .andExpect(jsonPath("$.data.status").value("ON_SALE"))
                .andExpect(jsonPath("$.data.visible").value(true));

        assertThat(detail(101))
                .containsEntry("highlights_html", "<p>오름</p>")
                .containsEntry("detail_html", "<p>제주 동쪽 3일</p>")
                .containsEntry("included_html", "<p>항공</p>")
                .containsEntry("excluded_html", null)
                .containsEntry("notice_html", null)
                .containsEntry("cancel_policy_html", null);
        assertThat(preserved(101)).as("기본정보·그림·일정·출발건은 그대로").isEqualTo(before);
        assertThat(jdbc.queryForObject("select updated_by from travel_product where id = 101", Long.class))
                .isEqualTo(9001L);
        assertThat(jdbc.queryForObject("select updated_at from travel_product where id = 101", Timestamp.class)
                .toInstant()).isAfter(FIXTURE_UPDATED_AT);

        // 편집 조회(A-11·A-12 탭이 여는 값)에도 걸러 저장한 값이 나온다
        mockMvc.perform(get("/api/admin/products/101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.highlightsHtml").value("<p>오름</p>"))
                .andExpect(jsonPath("$.data.includedHtml").value("<p>항공</p>"));
    }

    @Test
    @DisplayName("여섯 칸에 모두 null을 보내면 있던 칸도 비운다")
    void clearAll() throws Exception {
        saveDetail(101, body(null)).andExpect(status().isOk());

        assertThat(detail(101).values()).containsOnlyNulls();
    }

    @Test
    @DisplayName("칸을 하나라도 빼고 보내면 400이고 아무것도 바꾸지 않는다 — 빠진 칸을 비우는 것으로 읽지 않는다")
    void missingKey() throws Exception {
        saveDetail(101, "{\"detailHtml\": \"<p>소개</p>\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        assertThat(detail(101))
                .containsEntry("highlights_html", "<ul><li>오름</li></ul>")
                .containsEntry("detail_html", null);
    }

    @Test
    @DisplayName("없는 상품에 저장하면 404")
    void notFound() throws Exception {
        saveDetail(999, body(null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("상세내용을 저장하는 사이 다른 관리자가 기본정보(A-11)를 저장해도 서로의 칸을 옛 값으로 되돌리지 않는다")
    void saveWhileBasicInfoSaved() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        CountDownLatch changed = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);

        // 관리자 B: 상세내용을 바꾸고(상품을 읽어 둔 채) 커밋하기 전에 멈춘다
        Future<?> b = pool.submit(() -> tx.executeWithoutResult(status -> {
            adminProductService.updateDetail(101, new ProductDetailUpdateRequest(
                    null, "<p>B의 소개</p>", null, null, null, null), 9002L);
            changed.countDown();
            awaitQuietly(commit);
        }));
        assertThat(changed.await(10, TimeUnit.SECONDS)).isTrue();

        // 관리자 A: 그사이 같은 상품의 기본정보를 저장한다(이름·노출순서를 바꿈)
        mockMvc.perform(withCsrf(mockMvc, put("/api/admin/products/101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(basicInfo())))
                .andExpect(status().isOk());

        commit.countDown();
        b.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(jdbc.queryForMap("select name, display_order, detail_html from travel_product where id = 101"))
                .as("A의 기본정보와 B의 상세내용이 모두 남는다")
                .containsEntry("name", "제주 상품 수정 시험")
                .containsEntry("display_order", 7)
                .containsEntry("detail_html", "<p>B의 소개</p>");
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        saveDetail(101, body(null)).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "MEMBER")
    @DisplayName("관리자가 아닌 사용자는 403이고, 상세내용은 그대로다")
    void notAdmin() throws Exception {
        saveDetail(101, body(null)).andExpect(status().isForbidden());

        assertThat(detail(101)).containsEntry("highlights_html", "<ul><li>오름</li></ul>");
    }

    /** id 상품의 상세내용에 PUT으로 보낸다. */
    private ResultActions saveDetail(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, put("/api/admin/products/" + id + "/detail")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** 여섯 칸 모두 같은 값(JSON 글자 그대로, null이면 null)인 요청 본문. */
    private static String body(String value) {
        String json = value == null ? "null" : "\"" + value + "\"";
        return """
                {"highlightsHtml": %1$s, "detailHtml": %1$s, "includedHtml": %1$s,
                 "excludedHtml": %1$s, "noticeHtml": %1$s, "cancelPolicyHtml": %1$s}""".formatted(json);
    }

    /** DB에 저장된 상세내용 여섯 칸(null 값도 담는다). */
    private Map<String, Object> detail(long id) {
        return new HashMap<>(jdbc.queryForMap("""
                select highlights_html, detail_html, included_html, excluded_html, notice_html, cancel_policy_html
                from travel_product where id = ?
                """, id));
    }

    /** 상세내용을 저장해도 바뀌지 않아야 하는 기본정보·작성 기록과 그림·일정·출발건 수. */
    private Map<String, Object> preserved(long id) {
        return jdbc.queryForMap("""
                select product_code, name, summary, category_id, status, visible, display_order, default_max_pax,
                    created_by, created_at,
                    (select count(*) from product_image where product_id = p.id) as image_count,
                    (select count(*) from product_itinerary where product_id = p.id) as itinerary_count,
                    (select count(*) from travel_departure where product_id = p.id) as departure_count
                from travel_product p where p.id = ?
                """, id);
    }

    /** A-11 수정 폼의 요청(상품 101, 판매중 그대로). 이름과 노출순서를 바꾼다. */
    private static String basicInfo() {
        return """
                {
                  "productCode": "JJ-101",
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
                  "status": "ON_SALE",
                  "visible": true,
                  "displayOrder": 7
                }
                """;
    }

    /** 끼어들기 없이 latch를 기다린다(다른 스레드 안에서 쓴다). */
    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
