package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.product.dto.AdminDepartureBulkRequest;
import com.ieumtour.product.dto.AdminDepartureBulkResponse;
import com.ieumtour.product.service.AdminDepartureService;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 출발일 일괄 등록(A-22, POST /api/admin/departures/bulk). 시험마다 데이터를 새로 넣고 지운다. 시계 2026-12-01 12:00. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureBulkApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AdminDepartureService adminDepartureService;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    MovableClock clock;

    /** 시험마다 서버 시계를 처음 시각(한국 2026-12-01 12:00)으로 되돌린다. */
    @AfterEach
    void resetClock() {
        clock.reset();
    }

    static final String KEY = "6f1c2b9e-3d4a-4e8f-9b7c-0a1d2e3f4a5b";

    /** 올바른 일괄 등록: 상품 101에 12-20·12-21 두 줄. 마감일시는 비움(출발 3일 전 23:59:59). */
    static final String VALID = """
            {
              "requestId": "%s",
              "productId": 101,
              "openNow": false,
              "departures": [
                {
                  "departureCode": null, "departureDate": "2026-12-20", "returnDate": "2026-12-22", "startTime": null,
                  "departurePlace": "김포공항", "flightInfo": null, "minPax": 6, "maxPax": 20,
                  "bookingDeadline": null, "adminNote": null,
                  "prices": [
                    { "ageType": "ADULT", "price": 489000, "listPrice": null, "ageRuleText": "만 12세 이상" },
                    { "ageType": "CHILD", "price": 459000, "listPrice": null, "ageRuleText": null }
                  ]
                },
                {
                  "departureCode": null, "departureDate": "2026-12-21", "returnDate": "2026-12-23", "startTime": null,
                  "departurePlace": "김포공항", "flightInfo": null, "minPax": 6, "maxPax": 20,
                  "bookingDeadline": null, "adminNote": null,
                  "prices": [{ "ageType": "ADULT", "price": 489000, "listPrice": null, "ageRuleText": "만 12세 이상" }]
                }
              ]
            }
            """.formatted(KEY);

    /** 본문을 POST로 보낸다. */
    ResultActions bulk(String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, post("/api/admin/departures/bulk")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** VALID에서 칸 하나(path)만 value로 바꾼 본문. */
    static String with(String path, Object value) {
        return JsonPath.parse(VALID).set(path, value).jsonString();
    }

    /** 응답의 출발건 번호들. */
    static List<Long> ids(ResultActions result) throws Exception {
        List<Number> ids = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.ids");
        return ids.stream().map(Number::longValue).toList();
    }

    /** 출발건 수. */
    int departureCount() {
        return jdbcTemplate.queryForObject("select count(*) from travel_departure", Integer.class);
    }

    @Test
    @DisplayName("줄마다 출발건과 가격을 만들고 번호를 보낸 줄 순서대로 돌려준다 — 바로 모객이 꺼져 있으면 준비중, 요청 키·줄 번호를 남긴다")
    void create() throws Exception {
        List<Long> ids = ids(bulk(VALID).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true)));

        assertThat(ids).hasSize(2);
        assertThat(jdbcTemplate.queryForList(
                "select departure_date::text from travel_departure where id in (?, ?) order by bulk_seq",
                String.class, ids.get(0), ids.get(1))).containsExactly("2026-12-20", "2026-12-21");
        assertThat(jdbcTemplate.queryForList("select status from travel_departure where id in (?, ?)",
                String.class, ids.get(0), ids.get(1))).containsOnly("READY");
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from departure_price where departure_id in (?, ?)", Integer.class, ids.get(0), ids.get(1)))
                .isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "select bulk_request_id::text || ':' || bulk_seq from travel_departure where id = ?", String.class, ids.get(1)))
                .isEqualTo(KEY + ":1");
        // 마감일시를 비웠으니 출발 3일 전 23:59:59(한국 시간), 만든 관리자는 로그인한 관리자
        mockMvc.perform(get("/api/admin/departures/" + ids.get(0)))
                .andExpect(jsonPath("$.data.bookingDeadline").value("2026-12-17T23:59:59+09:00"));
        assertThat(jdbcTemplate.queryForObject("select created_by from travel_departure where id = ?", Long.class, ids.get(0)))
                .isEqualTo(9001L);
    }

    @Test
    @DisplayName("바로 모객을 켜면 모두 모객중으로 만든다")
    void openNow() throws Exception {
        List<Long> ids = ids(bulk(with("$.openNow", true)).andExpect(status().isOk()));

        assertThat(jdbcTemplate.queryForList("select status from travel_departure where id in (?, ?)",
                String.class, ids.get(0), ids.get(1))).containsOnly("OPEN");
    }

    @Test
    @DisplayName("한 줄이라도 틀리면 400과 그 줄·칸 이름(departures[1].returnDate)이고 아무것도 만들지 않는다")
    void oneBadRowSavesNothing() throws Exception {
        int before = departureCount();

        bulk(with("$.departures[1].returnDate", "2026-12-20"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("departures[1].returnDate")));
        bulk(with("$.departures[0].prices[0].price", -1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("departures[0].prices[0].price")));
        bulk(with("$.departures[0].prices[0].price", 65000.5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("departures[0].prices[0].price")));
        String fractionalPax = JsonPath.parse(VALID)
                .set("$.departures[0].minPax", 6.5).set("$.departures[0].maxPax", 6).jsonString();
        bulk(fractionalPax)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("departures[0].minPax")));

        assertThat(departureCount()).isEqualTo(before);
    }

    @Test
    @DisplayName("일괄 등록에서 둘째 줄 유아 판매가가 1억 원을 넘으면 모두 거절하고 1억 원이면 저장한다")
    void bulkPriceLimit() throws Exception {
        String body = JsonPath.parse(VALID)
                .add("$.departures[1].prices", Map.of("ageType", "INFANT", "price", 100_000_000))
                .jsonString();
        int before = departureCount();
        bulk(JsonPath.parse(body).set("$.departures[1].prices[1].price", 100_000_001).jsonString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("departures[1].prices[1].price")));
        assertThat(departureCount()).isEqualTo(before);

        List<Long> ids = ids(bulk(body).andExpect(status().isOk()));
        assertThat(ids).hasSize(2);
        mockMvc.perform(get("/api/admin/departures/" + ids.get(1)))
                .andExpect(jsonPath("$.data.prices[1].ageType").value("INFANT"))
                .andExpect(jsonPath("$.data.prices[1].price").value(100_000_000));
    }

    @Test
    @DisplayName("줄이 없거나, 요청 키·상품이 빠지면 400이고, 없는 상품은 404 PRODUCT_NOT_FOUND")
    void invalidRequest() throws Exception {
        bulk(with("$.departures", List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("departures")));
        bulk(with("$.requestId", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("requestId")));
        bulk(with("$.productId", 999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("같은 요청 키로 같은 내용을 다시 보내면 새로 만들지 않고 처음 번호를 돌려준다 — 같은 순간을 다른 시간대로 적어도 같다")
    void sameKeySameContent() throws Exception {
        String body = with("$.departures[0].bookingDeadline", "2026-12-18T18:00:00+09:00");
        List<Long> first = ids(bulk(body).andExpect(status().isOk()));
        int after = departureCount();

        List<Long> again = ids(bulk(body).andExpect(status().isOk()));
        String sameMomentUtc = JsonPath.parse(body).set("$.departures[0].bookingDeadline", "2026-12-18T09:00:00Z").jsonString();
        List<Long> utc = ids(bulk(sameMomentUtc).andExpect(status().isOk()));

        assertThat(again).isEqualTo(first);
        assertThat(utc).isEqualTo(first);
        assertThat(departureCount()).isEqualTo(after);
    }

    @Test
    @DisplayName("같은 요청 키로 한 줄의 가격이나 바로 모객만 바꿔 보내도 409 DEPARTURE_BULK_REQUEST_MISMATCH이고 아무것도 만들지 않는다")
    void sameKeyDifferentContent() throws Exception {
        bulk(VALID).andExpect(status().isOk());
        int after = departureCount();

        bulk(with("$.departures[0].prices[0].price", 690000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_BULK_REQUEST_MISMATCH"));
        bulk(with("$.openNow", true))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_BULK_REQUEST_MISMATCH"));

        assertThat(departureCount()).isEqualTo(after);
    }

    @Test
    @DisplayName("오늘 출발건을 만든 뒤 자정을 넘겨 같은 요청을 다시 보내면 처음 번호를, 내용을 바꾸면 409를, 새 요청 키면 지난 출발일 400을 돌려준다")
    void retryAfterMidnight() throws Exception {
        String today = with("$.departures[0].departureDate", "2026-12-01");
        List<Long> first = ids(bulk(today).andExpect(status().isOk()));
        int after = departureCount();
        // 시험 관리자 세션은 로그인 12시간 뒤 끝나므로, 자정 뒤의 재시도는 서비스를 바로 부른다(concurrentSameKey와 같다)
        clock.advance(Duration.ofDays(1));
        AdminDepartureBulkRequest same = jsonMapper.readValue(today, AdminDepartureBulkRequest.class);
        AdminDepartureBulkRequest changed = jsonMapper.readValue(
                JsonPath.parse(today).set("$.departures[0].prices[0].price", 690000).jsonString(), AdminDepartureBulkRequest.class);
        AdminDepartureBulkRequest newKey = new AdminDepartureBulkRequest(
                UUID.randomUUID(), same.productId(), same.openNow(), same.departures());

        assertThat(adminDepartureService.createBulk(same, 9001L).ids()).isEqualTo(first);
        assertThatThrownBy(() -> adminDepartureService.createBulk(changed, 9001L))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ProductErrorCode.DEPARTURE_BULK_REQUEST_MISMATCH));
        assertThatThrownBy(() -> adminDepartureService.createBulk(newKey, 9001L))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getFieldErrors())
                        .extracting(ApiResponse.FieldErrorDetail::field).containsExactly("departures[0].departureDate"));
        assertThat(departureCount()).isEqualTo(after);
    }

    @Test
    @DisplayName("같은 날에도 새 요청 키로는 새로 만든다(같은 날 다른 항공편)")
    void newKeyCreatesAgain() throws Exception {
        List<Long> first = ids(bulk(VALID).andExpect(status().isOk()));
        List<Long> second = ids(bulk(with("$.requestId", UUID.randomUUID().toString())).andExpect(status().isOk()));

        assertThat(second).doesNotContainAnyElementsOf(first);
    }

    @Test
    @DisplayName("같은 요청 키가 동시에 오면 늦은 쪽은 먼저 저장한 트랜잭션을 기다렸다가 그 결과와 견준다 — 같으면 먼저 만든 번호, 다르면 409")
    void concurrentSameKey() throws Exception {
        // 지문은 요청 키를 넣지 않으므로, 같은 내용을 다른 키로 먼저 만들어 그 지문을 얻는다
        AdminDepartureBulkRequest request = jsonMapper.readValue(VALID, AdminDepartureBulkRequest.class);
        AdminDepartureBulkResponse seed = adminDepartureService.createBulk(
                new AdminDepartureBulkRequest(UUID.randomUUID(), 101L, false, request.departures()), 9001L);
        String hash = jdbcTemplate.queryForObject(
                "select bulk_request_hash from travel_departure where id = ?", String.class, seed.ids().getFirst());

        List<Long> held = holdInsertsThenCreate(request, hash);
        assertThat(lastResult).isEqualTo(held);

        // 먼저 저장한 쪽의 지문이 다르면(다른 제출에 같은 키) 409
        jdbcTemplate.update("delete from departure_price where departure_id in (select id from travel_departure where bulk_request_id = ?::uuid)", KEY);
        jdbcTemplate.update("delete from travel_departure where bulk_request_id = ?::uuid", KEY);
        assertThatThrownBy(() -> holdInsertsThenCreate(request, "0".repeat(64)))
                .hasRootCauseInstanceOf(BusinessException.class)
                .rootCause().extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ProductErrorCode.DEPARTURE_BULK_REQUEST_MISMATCH);
    }

    private List<Long> lastResult;

    /**
     * 다른 스레드의 트랜잭션이 같은 키로 출발건 두 줄(지문 hash)을 넣고 커밋하지 않은 채로 있는 동안 일괄 등록을 부른다.
     * 등록이 유일 제약에서 기다리는 것을 DB에서 확인한 뒤 커밋한다. 넣은 번호를 돌려주고, 등록 결과는 lastResult에 둔다.
     */
    private List<Long> holdInsertsThenCreate(AdminDepartureBulkRequest request, String hash) throws Exception {
        CountDownLatch inserted = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<List<Long>> holder = pool.submit(() -> new TransactionTemplate(transactionManager).execute(status -> {
                List<Long> ids = List.of(insertHeld(0, hash), insertHeld(1, hash));
                inserted.countDown();
                await(commit);
                return ids;
            }));
            await(inserted);
            Future<AdminDepartureBulkResponse> creator = pool.submit(() -> adminDepartureService.createBulk(request, 9001L));

            assertThat(waitsOnLock()).as("늦은 쪽이 유일 제약에서 기다린다").isTrue();
            assertThat(creator.isDone()).isFalse();
            commit.countDown();

            List<Long> held = holder.get(5, TimeUnit.SECONDS);
            lastResult = creator.get(5, TimeUnit.SECONDS).ids();
            return held;
        } finally {
            commit.countDown();
            pool.shutdownNow();
        }
    }

    /** 다른 트랜잭션이 먼저 넣은 것처럼 같은 키·줄 번호의 출발건 한 줄을 넣고 번호를 돌려준다. */
    private long insertHeld(int seq, String hash) {
        return jdbcTemplate.queryForObject("""
                insert into travel_departure (product_id, departure_date, return_date, min_pax, max_pax, status,
                                              bulk_request_id, bulk_seq, bulk_request_hash)
                values (101, date '2026-12-20' + ?, date '2026-12-22' + ?, 6, 20, 'READY', ?::uuid, ?, ?)
                returning id
                """, Long.class, seq, seq, KEY, seq, hash);
    }

    /** 이 DB에서 잠금을 기다리는 연결이 생길 때까지 5초 동안 본다. */
    private boolean waitsOnLock() throws InterruptedException {
        for (int i = 0; i < 250; i++) {
            Integer waiting = jdbcTemplate.queryForObject(
                    "select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
                    Integer.class);
            if (waiting != null && waiting > 0) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    /** 5초 안에 열리지 않으면 시험을 멈춘다. */
    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("5초 안에 다음 단계로 가지 못했다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        bulk(VALID).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 403이고 출발건은 늘지 않는다")
    void customer() throws Exception {
        int before = departureCount();
        bulk(VALID).andExpect(status().isForbidden());
        assertThat(departureCount()).isEqualTo(before);
    }
}
