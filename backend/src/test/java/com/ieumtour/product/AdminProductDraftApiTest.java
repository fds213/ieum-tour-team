package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.AdminProductSaveResponse;
import com.ieumtour.product.dto.ProductBasicInfoRequest;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import com.ieumtour.product.repository.ProductDraftRepository;
import com.ieumtour.product.service.AdminProductService;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class AdminProductDraftApiTest {

    private static final String URL = "/api/admin/product-drafts";
    private static final long CATEGORY_ID = 11L;
    private static final long ADMIN_ID = 9001L;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    ProductDraftRepository draftRepository;

    @Autowired
    AdminProductService productService;

    @Test
    @WithLoginAdmin(id = 9002)
    @DisplayName("빈 폼도 만들고, 저장 시각과 번호로 정렬하며, 덮어쓸 때 빠진 칸을 비우고 버릴 수 있다")
    void saveListOverwriteAndDiscard() throws Exception {
        long first = createDraft("{}");
        long second = createDraft("""
                {
                  "productCode": "  DRAFT-ONLY  ",
                  "name": "  임시저장 이름  ",
                  "summary": "   ",
                  "categoryId": 11,
                  "defaultMinPax": 8,
                  "defaultMaxPax": 3,
                  "depositType": "FIXED"
                }
                """);
        long third = createDraft("{\"name\":\"이전 저장\"}");
        jdbc.update("update product_draft set updated_at = ? where id = ?",
                Timestamp.from(Instant.parse("2026-11-30T00:00:00Z")), third);

        assertThat(jdbc.queryForMap("select created_by, updated_by from product_draft where id = ?", second))
                .containsEntry("created_by", 9002L)
                .containsEntry("updated_by", 9002L);
        mockMvc.perform(get(URL).param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains((int) second, (int) first)))
                .andExpect(jsonPath("$.data.content[0].categoryPath").value("국내여행 › 제주"))
                .andExpect(jsonPath("$.data.content[1].productCode").value(nullValue()))
                .andExpect(jsonPath("$.data.page.totalElements").value(3));
        mockMvc.perform(get(URL + "/{id}", second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productCode").value("DRAFT-ONLY"))
                .andExpect(jsonPath("$.data.name").value("임시저장 이름"))
                .andExpect(jsonPath("$.data.summary").value(nullValue()))
                .andExpect(jsonPath("$.data.defaultMaxPax").value(3))
                .andExpect(jsonPath("$.data.depositAmount").value(nullValue()))
                .andExpect(jsonPath("$.data.productId").value(nullValue()));

        updateDraft(second, "{\"name\":\"다시 저장\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(second));
        mockMvc.perform(get(URL + "/{id}", second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("다시 저장"))
                .andExpect(jsonPath("$.data.productCode").value(nullValue()))
                .andExpect(jsonPath("$.data.categoryId").value(nullValue()))
                .andExpect(jsonPath("$.data.depositType").value(nullValue()));

        discardDraft(second).andExpect(status().isOk()).andExpect(jsonPath("$.data").value(nullValue()));
        mockMvc.perform(get(URL + "/{id}", second))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_NOT_FOUND"));
        updateDraft(second, "{}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_NOT_FOUND"));
        discardDraft(second).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"name,asc", "id,asc", ""})
    @WithLoginAdmin(id = 9002)
    @DisplayName("임시저장 목록에 정렬 값을 보내면 정렬 칸 오류를 돌려준다")
    void unsupportedSort(String sort) throws Exception {
        mockMvc.perform(get(URL).param("sort", sort))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("sort")));
    }

    @WithLoginAdmin
    @ParameterizedTest(name = "{0}이 잘못되면 필드 오류를 반환한다")
    @CsvSource({
            "defaultMaxPax, 0", "depositRate, 101", "days, 0", "categoryId, 999999",
            "status, '\"STOPPED\"'", "productType, '\"UNKNOWN\"'",
            "status, '\"CLOSED\"'",
            "productCode, '\"1234567890123456789012345678901\"'"
    })
    void rejectInvalidDraftFields(String field, String value) throws Exception {
        String body = "{\"%s\":%s}".formatted(field, value);
        mockMvc.perform(withCsrf(mockMvc, post(URL).contentType(MediaType.APPLICATION_JSON).content(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(field)));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("카테고리를 삭제하면 임시저장은 남고 카테고리만 비워진다")
    void removeCategoryOnly() throws Exception {
        jdbc.update("insert into category (id, name, display_order, visible) values (8001, '시험 카테고리', 1, true)");
        long draftId = createDraft("{\"categoryId\":8001,\"name\":\"카테고리 없어도 보관\"}");

        mockMvc.perform(withCsrf(mockMvc, delete("/api/admin/categories/{id}", 8001))).andExpect(status().isOk());
        mockMvc.perform(get(URL + "/{id}", draftId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("카테고리 없어도 보관"))
                .andExpect(jsonPath("$.data.categoryId").value(nullValue()));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않거나 관리자 권한이 없으면 임시저장 목록 접근을 거절한다")
    void requiresAdmin() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL).with(user("customer").roles("CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("없는 임시저장을 열면 404를 반환한다")
    void rejectsMissingDraft() throws Exception {
        mockMvc.perform(get(URL + "/{id}", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_NOT_FOUND"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("등록 오류는 임시저장을 보존하고, 등록에 성공하면 다시 등록하거나 덮어쓰거나 버릴 수 없다")
    void registerAndProtectDraft() throws Exception {
        long draftId = createDraft("{\"name\":\"보관한 이름\",\"productCode\":\"SAVED-DRAFT\"}");

        register(productRequest("DRAFT-INVALID", draftId).replace("\"balanceDueDays\": 14", "\"balanceDueDays\": -1"))
                .andExpect(status().isBadRequest());
        register(productRequest("JJ-101", draftId)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_CODE_DUPLICATE"));
        mockMvc.perform(get(URL + "/{id}", draftId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value(nullValue()))
                .andExpect(jsonPath("$.data.name").value("보관한 이름"));
        long productId = responseId(register(productRequest("DRAFT-REGISTERED", draftId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("등록할 상품")));
        register(productRequest("DRAFT-SECOND", draftId)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_REGISTERED"));
        updateDraft(draftId, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_REGISTERED"));
        discardDraft(draftId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_REGISTERED"));
        mockMvc.perform(get(URL + "/{id}", draftId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("보관한 이름"))
                .andExpect(jsonPath("$.data.productCode").value("SAVED-DRAFT"))
                .andExpect(jsonPath("$.data.productId").value(productId));
        mockMvc.perform(get(URL)).andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        assertThat(jdbc.queryForList("select product_code from travel_product where product_code in (?, ?)",
                String.class, "DRAFT-REGISTERED", "DRAFT-SECOND")).containsExactly("DRAFT-REGISTERED");
        register(productRequest("DRAFT-MISSING", 999999)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_DRAFT_NOT_FOUND"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("같은 임시저장을 미리 읽은 두 번째 요청이 행 잠금에서 기다리고 상품은 하나만 생긴다")
    void concurrentRegistrationUsesLatestLockedDraft() throws Exception {
        long draftId = createDraft("{}");
        CountDownLatch commitFirst = new CountDownLatch(1);
        CompletableFuture<Integer> firstPid = new CompletableFuture<>();
        CompletableFuture<Integer> secondPid = new CompletableFuture<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<AdminProductSaveResponse> first = pool.submit(() -> tx.execute(status -> {
                AdminProductSaveResponse result = productService.create(registration("DRAFT-RACE-1", draftId), ADMIN_ID);
                firstPid.complete(backendPid());
                awaitCommitSignal(commitFirst);
                return result;
            }));
            Future<AdminProductSaveResponse> second;
            try {
                int blocker = firstPid.get(10, TimeUnit.SECONDS);
                second = pool.submit(() -> tx.execute(status -> {
                    assertThat(draftRepository.findById(draftId).orElseThrow().getProductId()).isNull();
                    secondPid.complete(backendPid());
                    return productService.create(registration("DRAFT-RACE-2", draftId), ADMIN_ID);
                }));
                awaitDatabaseLock(blocker, secondPid.get(10, TimeUnit.SECONDS), second);
            } finally {
                commitFirst.countDown();
            }

            AdminProductSaveResponse winner = first.get(10, TimeUnit.SECONDS);
            ExecutionException failure = assertThrows(ExecutionException.class, () -> second.get(10, TimeUnit.SECONDS));
            assertThat(failure.getCause()).isInstanceOfSatisfying(BusinessException.class,
                    ex -> assertThat(ex.getErrorCode()).isEqualTo(ProductErrorCode.PRODUCT_DRAFT_REGISTERED));
            assertThat(draftRepository.findById(draftId).orElseThrow().getProductId()).isEqualTo(winner.id());
            assertThat(jdbc.queryForList("select product_code from travel_product where product_code in (?, ?)",
                    String.class, "DRAFT-RACE-1", "DRAFT-RACE-2")).containsExactly("DRAFT-RACE-1");
        }
    }

    /** 두 번째 트랜잭션이 실제로 첫 번째 트랜잭션의 PostgreSQL 행 잠금을 기다리는지 확인한다. */
    private void awaitDatabaseLock(int blocker, int waiter, Future<?> waiting) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!waiting.isDone() && System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("select ? = any(pg_blocking_pids(?))",
                    Boolean.class, blocker, waiter))) {
                return;
            }
            Thread.sleep(20);
        }
        fail("두 번째 등록 트랜잭션이 임시저장 행 잠금을 기다리지 않았습니다.");
    }

    /** 첫 번째 요청은 두 번째 요청의 잠금 대기를 확인한 뒤 커밋한다. */
    private static void awaitCommitSignal(CountDownLatch commit) {
        try {
            assertThat(commit.await(20, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("등록 시험이 중단됐습니다.", e);
        }
    }

    /** 현재 트랜잭션이 쓰는 PostgreSQL 연결 번호를 읽는다. */
    private int backendPid() {
        return jdbc.queryForObject("select pg_backend_pid()", Integer.class);
    }

    /** HTTP로 임시저장을 만들고 발급한 번호를 꺼낸다. */
    private long createDraft(String body) throws Exception {
        return responseId(mockMvc.perform(withCsrf(mockMvc,
                post(URL).contentType(MediaType.APPLICATION_JSON).content(body))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedAt").value("2026-12-01T12:00:00+09:00")));
    }

    /** HTTP로 기존 임시저장의 폼을 통째로 바꾼다. */
    private ResultActions updateDraft(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc,
                put(URL + "/{id}", id).contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    /** HTTP로 임시저장을 버린다. */
    private ResultActions discardDraft(long id) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, delete(URL + "/{id}", id)));
    }

    /** A-11 기존 상품 등록 API에 요청한다. */
    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc,
                post("/api/admin/products").contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    /** 공통 응답에서 저장한 번호를 읽는다. */
    private static long responseId(ResultActions actions) throws Exception {
        return ((Number) JsonPath.read(actions.andReturn().getResponse().getContentAsString(), "$.data.id")).longValue();
    }

    /** 두 등록 요청은 서로 다른 상품코드를 보내고 같은 임시저장을 사용한다. */
    private static ProductBasicInfoRequest registration(String code, long draftId) {
        return new ProductBasicInfoRequest(code, "등록할 상품", null, CATEGORY_ID, ProductType.PACKAGE,
                RegionType.DOMESTIC, null, 0, 1, 1, null, DepositType.FIXED, 1000L, null,
                14, ProductStatus.DRAFT, false, null, draftId);
    }

    /** 화면의 현재 폼 값과 임시저장 번호를 보낸다. */
    private static String productRequest(String code, long draftId) {
        return """
                {
                  "productCode": "%s",
                  "name": "등록할 상품",
                  "categoryId": 11,
                  "productType": "PACKAGE",
                  "regionType": "DOMESTIC",
                  "nights": 0,
                  "days": 1,
                  "defaultMinPax": 1,
                  "depositType": "FIXED",
                  "depositAmount": 1000,
                  "balanceDueDays": 14,
                  "status": "DRAFT",
                  "visible": false,
                  "draftId": %d
                }
                """.formatted(code, draftId);
    }
}
