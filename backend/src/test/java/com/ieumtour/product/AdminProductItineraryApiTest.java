package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.dto.AdminItinerarySaveRequest;
import com.ieumtour.product.dto.AdminItinerarySaveRequest.Day;
import com.ieumtour.product.service.AdminProductItineraryService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A-14 일차별 일정 조회·저장 (docs/api/product.md 「A-14 일정」). 시험마다 데이터를 새로 넣고 지운다 — 저장이 일정을 통째로
 * 바꾸므로 서로 영향을 주지 않게 한다. 시험 데이터: product/itinerary-fixtures.sql(201 일정 셋, 202 일정 없음).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/itinerary-fixtures.sql"}, executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminProductItineraryApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminProductItineraryService itineraryService;

    @Autowired
    TransactionTemplate tx;

    @Test
    @DisplayName("일정을 일차 순으로 읽고, 일정이 없는 준비중·숨김 상품은 빈 목록, 없는 상품은 404")
    void list() throws Exception {
        mockMvc.perform(get("/api/admin/products/201/itineraries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].dayNo", contains(1, 2, 3)))
                .andExpect(jsonPath("$.data[*].title", contains("김포 → 제주, 성산", "우도", "제주 → 김포")))
                .andExpect(jsonPath("$.data[0].contentHtml").value("<p>성산일출봉</p>"))
                .andExpect(jsonPath("$.data[0].mealDinner").value("흑돼지 구이"))
                .andExpect(jsonPath("$.data[1].hotel").doesNotExist());
        mockMvc.perform(get("/api/admin/products/202/itineraries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", empty()));
        mockMvc.perform(get("/api/admin/products/999/itineraries"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("보낸 순서대로 1일차부터 다시 매기고, 보내지 않은 일차는 지우며, 글은 다듬고 HTML은 거르고, 상품 수정자·수정 시각을 바꾼다")
    void save() throws Exception {
        save(201, """
                {"days": [
                  {"title": "우도", "mealBreakfast": "호텔식"},
                  {"title": " 김포 → 제주 ", "contentHtml": "<p>성산</p><script>alert(1)</script>", "hotel": "  "}
                ]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].dayNo", contains(1, 2)))
                .andExpect(jsonPath("$.data[*].title", contains("우도", "김포 → 제주")))
                .andExpect(jsonPath("$.data[1].contentHtml").value("<p>성산</p>"))
                .andExpect(jsonPath("$.data[1].hotel").doesNotExist());

        assertThat(days(201)).containsExactly("1 우도", "2 김포 → 제주");
        assertThat(jdbc.queryForList("select created_by from product_itinerary where product_id = 201", Long.class))
                .containsOnly(9001L);
        assertProductUpdatedBy(9001L);
        assertThat(jdbc.queryForObject("select updated_at from travel_product where id = 201", OffsetDateTime.class)
                .toInstant()).isEqualTo(FixedClockConfig.NOW);
    }

    @Test
    @DisplayName("같은 상품에 두 번 이어 저장해도 일차 번호가 겹치지 않고, 빈 목록을 보내면 일정을 모두 지운다")
    void saveTwiceThenClear() throws Exception {
        save(201, "{\"days\": [{\"title\": \"하나\"}, {\"title\": \"둘\"}]}").andExpect(status().isOk());
        save(201, "{\"days\": [{\"title\": \"가\"}, {\"title\": \"나\"}, {\"title\": \"다\"}]}")
                .andExpect(status().isOk());
        assertThat(days(201)).containsExactly("1 가", "2 나", "3 다");

        save(201, "{\"days\": []}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", empty()));
        assertThat(days(201)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(delimiter = '|', value = {
        "{\"days\": [{\"title\": \"　\"}]}                                        | days[0].title",
        "{\"days\": [{\"title\": \"하나\"}, {\"title\": \"TITLE_201\"}]}   | days[1].title",
        "{\"days\": [{\"title\": \"하나\", \"hotel\": \"HOTEL_201\"}]}             | days[0].hotel",
        "{\"days\": [{\"title\": \"하나\", \"mealLunch\": \"MEAL_101\"}]}          | days[0].mealLunch",
        "{}                                                                      | days"})
    @DisplayName("입력이 잘못되면 400과 그 칸 이름이고, 일정과 상품 수정자는 그대로다")
    void invalid(String body, String field) throws Exception {
        String filled = body.replace("TITLE_201", "가".repeat(201))
                .replace("HOTEL_201", "가".repeat(201))
                .replace("MEAL_101", "가".repeat(101));
        save(201, filled)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(field)));

        assertThat(days(201)).containsExactly("1 김포 → 제주, 성산", "2 우도", "3 제주 → 김포");
        assertProductUpdatedBy(9002L);
    }

    @ParameterizedTest(name = "[{index}] 상품 번호 {0}")
    @ValueSource(longs = {999, 0})
    @DisplayName("없는 상품(0 이하 번호 포함)에 저장하면 404")
    void saveNotFound(long productId) throws Exception {
        save(productId, "{\"days\": [{\"title\": \"하나\"}]}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("옛 일차를 지운 뒤 새 일차를 넣다가 실패하면(둘째 일차 제목이 표의 200자를 넘김) 모두 되돌려 이전 일정이 남는다")
    void rollbackWhenInsertFails() {
        // 요청 검사(@Size)는 Controller에서 하므로, Service를 바로 불러 DB에서 실패하게 한다
        AdminItinerarySaveRequest request = new AdminItinerarySaveRequest(
                List.of(day("하나"), day("가".repeat(201))));

        Throwable thrown = catchThrowable(() -> itineraryService.saveItineraries(201, request, 9001L));

        assertThat(thrown).isNotNull();
        assertThat(days(201)).containsExactly("1 김포 → 제주, 성산", "2 우도", "3 제주 → 김포");
        assertProductUpdatedBy(9002L);
    }

    @Test
    @DisplayName("같은 상품의 일정을 두 관리자가 동시에 저장하면 뒤에 온 쪽이 앞의 커밋을 기다렸다가 저장한다 — 일차 번호가 겹쳐 실패하지 않는다")
    void concurrentSaves() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch saved = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);

        // 관리자 B: 일정을 둘로 바꾸고 커밋하기 전에 멈춘다.
        Future<?> b = pool.submit(() -> tx.executeWithoutResult(status -> {
            itineraryService.saveItineraries(
                    201, new AdminItinerarySaveRequest(List.of(day("B 하나"), day("B 둘"))), 9002L);
            saved.countDown();
            awaitQuietly(commit);
        }));
        assertThat(saved.await(10, TimeUnit.SECONDS)).isTrue();

        // 관리자 A: 그사이 같은 상품의 일정을 하나로 바꾼다. B가 잡은 상품 행을 기다린다.
        Future<?> a = pool.submit(() -> itineraryService.saveItineraries(
                201, new AdminItinerarySaveRequest(List.of(day("A 하나"))), 9001L));
        waitUntilSomeoneWaitsForLock();
        commit.countDown();

        b.get(10, TimeUnit.SECONDS);
        a.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(days(201)).as("나중에 커밋한 A의 일정만 남는다").containsExactly("1 A 하나");
        assertProductUpdatedBy(9001L);
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/admin/products/201/itineraries")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "MEMBER")
    @DisplayName("관리자가 아닌 사용자는 403이고, 일정은 그대로다")
    void notAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/products/201/itineraries")).andExpect(status().isForbidden());
        save(201, "{\"days\": []}").andExpect(status().isForbidden());
        assertThat(days(201)).hasSize(3);
    }

    /** id 상품의 일정에 PUT으로 보낸다. */
    private ResultActions save(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, put("/api/admin/products/" + id + "/itineraries")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** DB에 남은 일정을 「일차 제목」 모양으로 일차 순으로 읽는다. */
    private List<String> days(long productId) {
        return jdbc.queryForList(
                "select day_no || ' ' || title from product_itinerary where product_id = ? order by day_no",
                String.class, productId);
    }

    /** 상품 201의 수정자를 확인한다. */
    private void assertProductUpdatedBy(long adminId) {
        assertThat(jdbc.queryForObject("select updated_by from travel_product where id = 201", Long.class))
                .isEqualTo(adminId);
    }

    /** 제목만 있는 일차. */
    private static Day day(String title) {
        return new Day(title, null, null, null, null, null);
    }

    /** pg_stat_activity에 잠금을 기다리는 연결이 생길 때까지 기다린다(10초까지). */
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

    /** 끼어들기 없이 latch를 기다린다(다른 스레드 안에서 쓴다). */
    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
