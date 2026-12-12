package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.product.dto.AdminCategoryOrderRequest;
import com.ieumtour.product.dto.AdminCategorySaveRequest;
import com.ieumtour.product.service.AdminCategoryService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A-16 카테고리 등록·수정·순서 바꾸기·삭제 (docs/api/product.md 「A-16 카테고리」). 시험마다 카테고리를 새로 넣고 지운다 — 시험이
 * 나무를 고치므로 서로 영향을 주지 않게 한다. 시험 데이터: product/category-fixtures.sql.
 *
 * <pre>
 * 1 국내여행 ─ 11 화성 · 12 제주(상품 있음) · 13 빈 지역(숨김)
 * 2 해외여행 ─ 21 일본
 * 3 빈 최상위
 * </pre>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/category-fixtures.sql"}, executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminCategoryApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminCategoryService adminCategoryService;

    @Autowired
    TransactionTemplate tx;

    @Test
    @DisplayName("하위 카테고리를 만들면 이름 앞뒤 빈칸을 지우고 그 단계 맨 뒤에 붙이며 작성자를 기록한다")
    void createChild() throws Exception {
        send(post("/api/admin/categories"), "{\"name\": \" 남부 \", \"parentId\": 1, \"visible\": true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("남부"))
                .andExpect(jsonPath("$.data.visible").value(true))
                .andExpect(jsonPath("$.data.displayOrder").value(4))
                .andExpect(jsonPath("$.data.children", empty()));

        assertThat(jdbc.queryForMap("select parent_id, created_by, updated_by from category where name = '남부'"))
                .containsEntry("parent_id", 1L)
                .containsEntry("created_by", 9001L)
                .containsEntry("updated_by", 9001L);
        tree().andExpect(jsonPath("$.data[0].children[*].name", contains("화성", "제주", "빈 지역", "남부")));
    }

    @Test
    @DisplayName("상위를 비우면 최상위 맨 뒤에 만든다")
    void createTopLevel() throws Exception {
        send(post("/api/admin/categories"), "{\"name\": \"체험\", \"parentId\": null, \"visible\": false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayOrder").value(4))
                .andExpect(jsonPath("$.data.visible").value(false));

        tree().andExpect(jsonPath("$.data[*].name", contains("국내여행", "해외여행", "빈 최상위", "체험")));
    }

    /** 등록 요청의 입력 오류와 오류가 붙을 칸. */
    static Stream<Arguments> invalidCreateRequests() {
        return Stream.of(
                Arguments.of("{\"name\": \"　\", \"parentId\": 1, \"visible\": true}", "name"),
                Arguments.of("{\"name\": \"" + "가".repeat(51) + "\", \"parentId\": 1, \"visible\": true}", "name"),
                Arguments.of("{\"name\": \"남부\", \"parentId\": 1}", "visible"),
                Arguments.of("{\"name\": \"남부\", \"parentId\": 999, \"visible\": true}", "parentId"),
                Arguments.of("{\"name\": \"남부\", \"parentId\": 11, \"visible\": true}", "parentId"),
                Arguments.of("{\"name\": \"남부\", \"parentId\": 0, \"visible\": true}", "parentId"));
    }

    @ParameterizedTest(name = "[{index}] {1} 칸 오류")
    @MethodSource("invalidCreateRequests")
    @DisplayName("빈 이름·긴 이름·빠진 노출, 없거나 하위인 상위로는 만들지 않는다(2단계까지)")
    void createInvalid(String body, String field) throws Exception {
        send(post("/api/admin/categories"), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(field)));

        assertThat(jdbc.queryForObject("select count(*) from category", Long.class)).isEqualTo(7L);
    }

    @Test
    @DisplayName("상위가 그대로면 이름·노출만 고치고 노출순서는 그대로 두며 하위를 함께 돌려준다")
    void updateNameAndVisible() throws Exception {
        send(put("/api/admin/categories/1"), "{\"name\": \"국내\", \"parentId\": null, \"visible\": false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("국내"))
                .andExpect(jsonPath("$.data.visible").value(false))
                .andExpect(jsonPath("$.data.displayOrder").value(1))
                .andExpect(jsonPath("$.data.children[*].id", contains(11, 12, 13)));

        assertThat(jdbc.queryForMap("select created_by, updated_by from category where id = 1"))
                .containsEntry("created_by", null)
                .containsEntry("updated_by", 9001L);
    }

    @Test
    @DisplayName("상위를 바꾸면 새 단계의 맨 뒤로 간다")
    void moveToAnotherParent() throws Exception {
        send(put("/api/admin/categories/21"), "{\"name\": \"일본\", \"parentId\": 1, \"visible\": true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayOrder").value(4));

        tree().andExpect(jsonPath("$.data[0].children[*].id", contains(11, 12, 13, 21)))
                .andExpect(jsonPath("$.data[1].children", empty()));
    }

    @Test
    @DisplayName("하위의 상위를 비우면 최상위 맨 뒤로 올라간다")
    void moveToTopLevel() throws Exception {
        send(put("/api/admin/categories/13"), "{\"name\": \"빈 지역\", \"parentId\": null, \"visible\": false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayOrder").value(4));

        tree().andExpect(jsonPath("$.data[*].id", contains(1, 2, 3, 13)))
                .andExpect(jsonPath("$.data[0].children[*].id", contains(11, 12)));
    }

    @ParameterizedTest(name = "[{index}] {0}번을 {1}번 아래로")
    @CsvSource({
        "1, 1",   // 자기 자신
        "1, 2",   // 하위가 있는 카테고리를 옮기면 3단계
        "3, 11",  // 하위 카테고리 아래
        "3, 999", // 없는 상위
    })
    @DisplayName("자기 자신, 3단계가 되는 상위, 없는 상위로는 옮기지 않는다")
    void updateInvalidParent(long id, long parentId) throws Exception {
        send(put("/api/admin/categories/" + id),
                        "{\"name\": \"이름\", \"parentId\": " + parentId + ", \"visible\": true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("parentId")));

        assertThat(jdbc.queryForObject("select name from category where id = ?", String.class, id))
                .isNotEqualTo("이름");
    }

    @Test
    @DisplayName("카테고리 수정 본문에서 이름이 비면 이름 칸 오류를 돌려준다")
    void invalidNameInUpdateBody() throws Exception {
        send(put("/api/admin/categories/12"), "{\"name\": \" \", \"parentId\": 1, \"visible\": true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("name")));
    }

    @Test
    @DisplayName("parentId 칸을 빼고 보내면 최상위로 옮기지 않고 400이다(만들기·고치기 모두)")
    void missingParentIdKey() throws Exception {
        send(put("/api/admin/categories/12"), "{\"name\": \"제주도\", \"visible\": true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        send(post("/api/admin/categories"), "{\"name\": \"남부\", \"visible\": true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        assertThat(jdbc.queryForMap("select name, parent_id from category where id = 12"))
                .containsEntry("name", "제주")
                .containsEntry("parent_id", 1L);
        assertThat(jdbc.queryForObject("select count(*) from category", Long.class)).isEqualTo(7L);
    }

    @Test
    @DisplayName("없는 카테고리를 고치면 404")
    void updateNotFound() throws Exception {
        send(put("/api/admin/categories/999"), "{\"name\": \"없음\", \"parentId\": 1, \"visible\": true}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    @DisplayName("한 단계의 순서를 보낸 순서대로 1부터 다시 매기고 전체 나무를 돌려준다")
    void reorderChildren() throws Exception {
        send(patch("/api/admin/categories/order"), "{\"parentId\": 1, \"categoryIds\": [13, 11, 12]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", contains(1, 2, 3)))
                .andExpect(jsonPath("$.data[0].children[*].id", contains(13, 11, 12)))
                .andExpect(jsonPath("$.data[0].children[*].displayOrder", contains(1, 2, 3)));

        assertThat(jdbc.queryForMap("select display_order, updated_by from category where id = 13"))
                .containsEntry("display_order", 1)
                .containsEntry("updated_by", 9001L);
    }

    @Test
    @DisplayName("상위를 비우면 최상위끼리 순서를 바꾼다")
    void reorderTopLevel() throws Exception {
        send(patch("/api/admin/categories/order"), "{\"parentId\": null, \"categoryIds\": [3, 1, 2]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", contains(3, 1, 2)))
                .andExpect(jsonPath("$.data[*].displayOrder", contains(1, 2, 3)));
    }

    @Test
    @DisplayName("순서를 바꾸는 사이 다른 관리자가 그 단계의 카테고리를 옮기면, 기다렸다가 바뀐 단계를 보고 400 — 옛 상위로 되돌리지 않는다")
    void reorderWaitsForConcurrentMove() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch moved = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);

        // 관리자 B: 「제주」를 최상위로 올리고, 커밋하기 전에 멈춘다.
        Future<?> b = pool.submit(() -> tx.executeWithoutResult(status -> {
            adminCategoryService.update(12, new AdminCategorySaveRequest("제주", null, true), 9002L);
            moved.countDown();
            awaitQuietly(commit);
        }));
        assertThat(moved.await(10, TimeUnit.SECONDS)).isTrue();

        // 관리자 A: 그사이 국내여행 아래 순서를 바꾼다. B가 잡은 「제주」 행을 기다린다.
        Future<?> a = pool.submit(() -> adminCategoryService.reorder(
                new AdminCategoryOrderRequest(1L, List.of(13L, 11L, 12L)), 9001L));
        waitUntilSomeoneWaitsForLock();
        commit.countDown();

        b.get(10, TimeUnit.SECONDS);
        Throwable thrown = catchThrowable(() -> a.get(10, TimeUnit.SECONDS));
        pool.shutdown();

        assertThat(jdbc.queryForObject("select parent_id from category where id = 12", Long.class))
                .as("「제주」는 B가 올린 최상위 그대로").isNull();
        assertThat(thrown).hasCauseInstanceOf(BusinessException.class);
        assertThat(((BusinessException) thrown.getCause()).getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
        "{\"parentId\": 1, \"categoryIds\": [11, 12]}",          // 빠진 번호
        "{\"parentId\": 1, \"categoryIds\": [11, 12, 13, 21]}",  // 다른 단계의 번호
        "{\"parentId\": 1, \"categoryIds\": [11, 12, 12]}",      // 같은 번호 두 번
        "{\"parentId\": 999, \"categoryIds\": [11]}",            // 없는 상위
        "{\"parentId\": 1, \"categoryIds\": []}",                // 빈 목록
    })
    @DisplayName("보낸 번호가 그 단계와 정확히 같지 않으면 400이고 순서는 그대로다")
    void reorderMismatch(String body) throws Exception {
        send(patch("/api/admin/categories/order"), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("categoryIds")));

        tree().andExpect(jsonPath("$.data[0].children[*].id", contains(11, 12, 13)));
    }

    @Test
    @DisplayName("하위도 상품도 없는 카테고리는 행을 지운다")
    void deleteUnused() throws Exception {
        send(delete("/api/admin/categories/13"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isEmpty());
        send(delete("/api/admin/categories/3"), null).andExpect(status().isOk());

        assertThat(jdbc.queryForList("select id from category order by id", Long.class))
                .containsExactly(1L, 2L, 11L, 12L, 21L);
    }

    @ParameterizedTest(name = "[{index}] {0}번")
    @CsvSource({
        "12", // 준비중·숨김 상품이 달려 있다
        "1",  // 하위 카테고리가 있다
    })
    @DisplayName("상품(판매상태·노출과 상관없이)이나 하위가 달린 카테고리는 지우지 않고 409")
    void deleteInUse(long id) throws Exception {
        send(delete("/api/admin/categories/" + id), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_IN_USE"));

        assertThat(jdbc.queryForObject("select count(*) from category where id = ?", Long.class, id)).isEqualTo(1L);
    }

    @Test
    @DisplayName("없는 카테고리를 지우면 404")
    void deleteNotFound() throws Exception {
        send(delete("/api/admin/categories/999"), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 만들 수 없다(401)")
    void anonymous() throws Exception {
        send(post("/api/admin/categories"), "{\"name\": \"남부\", \"parentId\": 1, \"visible\": true}")
                .andExpect(status().isUnauthorized());

        assertThat(jdbc.queryForObject("select count(*) from category", Long.class)).isEqualTo(7L);
    }

    @Test
    @WithMockUser(roles = "MEMBER")
    @DisplayName("관리자가 아닌 사용자는 만들거나 지울 수 없다(403)")
    void notAdmin() throws Exception {
        send(post("/api/admin/categories"), "{\"name\": \"남부\", \"parentId\": 1, \"visible\": true}")
                .andExpect(status().isForbidden());
        send(delete("/api/admin/categories/13"), null).andExpect(status().isForbidden());

        assertThat(jdbc.queryForObject("select count(*) from category", Long.class)).isEqualTo(7L);
    }

    /** CSRF 값을 붙여 보낸다. 본문이 있으면 JSON으로. */
    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(withCsrf(mockMvc, request));
    }

    /** 다른 연결이 행 잠금을 기다리기 시작할 때까지(최대 10초) 본다. */
    private void waitUntilSomeoneWaitsForLock() throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            Long waiting = jdbc.queryForObject("""
                    select count(*) from pg_stat_activity
                    where datname = current_database() and wait_event_type = 'Lock'
                    """, Long.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("잠금을 기다리는 연결이 없습니다");
    }

    /** 시험 스레드에서 신호를 기다린다. */
    private static void awaitQuietly(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("신호가 오지 않았습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    /** 관리자 카테고리 나무를 다시 읽는다. */
    private ResultActions tree() throws Exception {
        return mockMvc.perform(get("/api/admin/categories")).andExpect(status().isOk());
    }
}
