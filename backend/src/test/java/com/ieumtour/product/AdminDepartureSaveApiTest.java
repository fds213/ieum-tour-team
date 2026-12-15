package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.dto.AdminDepartureSaveRequest;
import com.ieumtour.product.service.AdminDepartureService;
import com.ieumtour.product.service.DepartureSeatService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 출발일 등록(A-21, POST /api/admin/departures). 출발건을 만들므로 시험마다 데이터를 새로 넣고 지운다. 시계 2026-12-01 12:00. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureSaveApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AdminDepartureService adminDepartureService;

    @Autowired
    DepartureSeatService departureSeatService;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JsonMapper jsonMapper;

    /** 올바른 등록 요청: 상품 101, 12-20 출발, 최소 6·최대 20, 성인은 정가 있음(할인), 아동은 정가 없음. */
    static final String VALID = """
            {
              "productId": 101,
              "departureCode": "JJ-1220",
              "departureDate": "2026-12-20",
              "returnDate": "2026-12-22",
              "startTime": null,
              "departurePlace": "김포공항",
              "flightInfo": null,
              "minPax": 6,
              "maxPax": 20,
              "bookingDeadline": "2026-12-18T18:00:00+09:00",
              "adminNote": null,
              "prices": [
                { "ageType": "ADULT", "price": 489000, "listPrice": 529000, "ageRuleText": "만 12세 이상" },
                { "ageType": "CHILD", "price": 459000, "listPrice": null, "ageRuleText": null }
              ]
            }
            """;

    /** 본문을 POST로 보낸다. */
    ResultActions create(String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, post("/api/admin/departures")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** VALID에서 칸 하나(path)만 value로 바꾼 본문. */
    static String with(String path, Object value) {
        return JsonPath.parse(VALID).set(path, value).jsonString();
    }

    /** 출발건 수(한꺼번에 저장·취소되는지 보려고). */
    int departureCount() {
        return jdbcTemplate.queryForObject("select count(*) from travel_departure", Integer.class);
    }

    @Test
    @DisplayName("등록하면 준비중·예약 0으로 만들고, 정가·등록한 관리자를 저장한다")
    void create() throws Exception {
        String response = create(VALID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(response, "$.data.id")).longValue();

        mockMvc.perform(get("/api/admin/departures/" + id))
                .andExpect(jsonPath("$.data.status").value("READY"))
                .andExpect(jsonPath("$.data.reservedPax").value(0))
                .andExpect(jsonPath("$.data.bookingDeadline").value("2026-12-18T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.prices[*].ageType", contains("ADULT", "CHILD")))
                .andExpect(jsonPath("$.data.prices[0].listPrice").value(529000))
                .andExpect(jsonPath("$.data.prices[1].listPrice").doesNotExist());

        // @WithLoginAdmin 기본 관리자 번호가 created_by에 들어간다
        assertThat(jdbcTemplate.queryForObject(
                "select created_by from travel_departure where id = ?", Long.class, id)).isEqualTo(9001L);
    }

    @Test
    @DisplayName("등록할 때 성인 판매가는 1억 원까지이고 정가는 더 높아도 된다")
    void createPriceLimit() throws Exception {
        String body = JsonPath.parse(VALID)
                .set("$.prices[0].price", 100_000_000)
                .set("$.prices[0].listPrice", 110_000_000)
                .jsonString();
        int before = departureCount();
        create(JsonPath.parse(body).set("$.prices[0].price", 100_000_001).jsonString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("prices[0].price")));
        assertThat(departureCount()).isEqualTo(before);

        String response = create(body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(response, "$.data.id");
        mockMvc.perform(get("/api/admin/departures/" + id))
                .andExpect(jsonPath("$.data.prices[0].price").value(100_000_000))
                .andExpect(jsonPath("$.data.prices[0].listPrice").value(110_000_000));
    }

    @Test
    @DisplayName("마감일시를 비우면 출발 3일 전 23:59:59(한국 시간)로 채운다")
    void defaults() throws Exception {
        String body = with("$.bookingDeadline", null);
        String response = create(body).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(response, "$.data.id")).longValue();

        mockMvc.perform(get("/api/admin/departures/" + id))
                .andExpect(jsonPath("$.data.bookingDeadline").value("2026-12-17T23:59:59+09:00"));
    }

    @Test
    @DisplayName("칸끼리 맞지 않으면 400 INVALID_INPUT과 그 칸 이름, 출발건은 늘지 않는다")
    void invalid() throws Exception {
        Object[][] cases = {
                // 바꿀 칸, 값, 오류 칸
                {"$.productId", null, "productId"},
                {"$.returnDate", "2026-12-19", "returnDate"},       // 귀국일 < 출발일
                {"$.departureDate", "2026-11-30", "departureDate"}, // 지난 날짜(시계 12-01)
                {"$.maxPax", 5, "maxPax"},                          // 최소 6 > 최대 5
                {"$.bookingDeadline", "2026-12-20T00:00:00+09:00", "bookingDeadline"}, // 출발일 0시와 같음
                {"$.prices[0].ageType", "INFANT", "prices"},        // 성인 없음
                {"$.prices[1].ageType", "ADULT", "prices"},         // 성인 둘
                {"$.prices[0].listPrice", 489000, "prices[0].listPrice"}, // 정가 = 판매가
        };
        int before = departureCount();
        for (Object[] c : cases) {
            create(with((String) c[0], c[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(c[2])));
        }
        assertThat(departureCount()).isEqualTo(before);
    }

    @Test
    @DisplayName("한 칸만 보고 알 수 있는 잘못(필수 칸 빠짐·음수 가격·빈 가격 목록·가격 목록의 빈 칸)도 400")
    void invalidField() throws Exception {
        create(JsonPath.parse(VALID).delete("$.minPax").jsonString()).andExpect(status().isBadRequest());
        create(with("$.prices[0].price", -1)).andExpect(status().isBadRequest());
        create(with("$.prices", List.of())).andExpect(status().isBadRequest());
        create(with("$.prices", Arrays.asList((Object) null)))   // [null] — @Valid만으로는 건너뛰어 500이 났다(PR #109 리뷰)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("없는 상품이면 404 PRODUCT_NOT_FOUND")
    void productNotFound() throws Exception {
        create(with("$.productId", 999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    /** id 출발건에 PUT으로 보낸다. */
    ResultActions update(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, put("/api/admin/departures/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** VALID를 출발일 12-10·귀국 12-12로 옮기고, 칸 하나(path)를 더 바꾼 수정 본문. */
    static String edit(String path, Object value) {
        return JsonPath.parse(VALID)
                .set("$.departureDate", "2026-12-10")
                .set("$.returnDate", "2026-12-12")
                .set("$.bookingDeadline", null)
                .set(path, value)
                .jsonString();
    }

    @Test
    @DisplayName("수정하면 칸과 수정한 관리자가 바뀌고, 상태·예약 인원은 그대로, 빠진 연령의 가격은 지운다")
    void update() throws Exception {
        update(1011, edit("$.maxPax", 18))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(get("/api/admin/departures/1011"))
                .andExpect(jsonPath("$.data.maxPax").value(18))
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.reservedPax").value(5))
                .andExpect(jsonPath("$.data.bookingDeadline").value("2026-12-07T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.prices[*].ageType", contains("ADULT", "CHILD")));  // 유아 줄은 지워짐
        assertThat(jdbcTemplate.queryForObject(
                "select updated_by from travel_departure where id = 1011", Long.class)).isEqualTo(9001L);
    }

    @Test
    @DisplayName("아동 판매가를 1억 원으로 수정하고 1원 더 올리면 거절하고 기존 값을 유지한다")
    void updatePriceLimit() throws Exception {
        update(1011, edit("$.prices[1].price", 100_000_000)).andExpect(status().isOk());
        update(1011, edit("$.prices[1].price", 100_000_001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("prices[1].price")));
        mockMvc.perform(get("/api/admin/departures/1011"))
                .andExpect(jsonPath("$.data.prices[1].price").value(100_000_000));
    }

    @Test
    @DisplayName("정원을 예약 인원보다 적게 줄이면 409, 정원을 넘겨 받은 출발건도 그대로 두거나 늘리면 된다")
    void maxPax() throws Exception {
        // 예약 5인데 4로 줄임. 최소 인원(6)도 낮춰야 입력 검사(최대 ≥ 최소)를 지나 정원 검사에 닿는다
        String shrink = JsonPath.parse(edit("$.maxPax", 4)).set("$.minPax", 1).jsonString();
        update(1011, shrink)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_MAX_PAX_TOO_SMALL"));

        // 1010: 정원 10, 예약 12 (관리자가 넘겨 받음). 날짜만 12-12로 맞춰 보낸다
        String same = JsonPath.parse(edit("$.maxPax", 10)).set("$.departureDate", "2026-12-12")
                .set("$.returnDate", "2026-12-14").jsonString();
        update(1010, same).andExpect(status().isOk());
        String more = JsonPath.parse(same).set("$.maxPax", 11).jsonString();
        update(1010, more).andExpect(status().isOk());
    }

    @Test
    @DisplayName("수정의 본문 칸 오류도 본문 칸 이름으로 나간다 — 주소 번호에 @Positive가 있어도 request가 아니다(#188)")
    void updateFieldName() throws Exception {
        update(1011, JsonPath.parse(edit("$.maxPax", 18)).delete("$.minPax").jsonString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("minPax")));
        update(1011, edit("$.prices[0].price", -1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("prices[0].price")));
    }

    @Test
    @DisplayName("최대 인원을 비워 등록하면 인원 제한 없는 출발건이고, 최소 인원과 견주지 않는다")
    void createWithoutMaxPax() throws Exception {
        String response = create(with("$.maxPax", null)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(response, "$.data.id")).longValue();

        mockMvc.perform(get("/api/admin/departures/" + id))
                .andExpect(jsonPath("$.data.maxPax").doesNotExist())
                .andExpect(jsonPath("$.data.remainingPax").doesNotExist());
        assertThat(jdbcTemplate.queryForObject(
                "select max_pax from travel_departure where id = ?", Integer.class, id)).isNull();
    }

    @Test
    @DisplayName("최대 인원 비우기 → 빈 채로 다른 칸만 수정 → 빈 값에 예약보다 작은 수는 409, 큰 수는 저장(#110)")
    void clearMaxPax() throws Exception {
        // 1011: 최대 20, 예약 5. 비우기
        update(1011, edit("$.maxPax", null)).andExpect(status().isOk());
        assertThat(maxPax(1011)).isNull();

        // 빈 채로 다른 칸만
        update(1011, JsonPath.parse(edit("$.maxPax", null)).set("$.departurePlace", "청주공항").jsonString())
                .andExpect(status().isOk());
        assertThat(maxPax(1011)).isNull();

        // 빈 값(제한 없음)에 숫자를 넣는 것도 줄이기 — 예약 5보다 작으면 409이고 그대로 빈 값
        update(1011, JsonPath.parse(edit("$.maxPax", 4)).set("$.minPax", 1).jsonString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_MAX_PAX_TOO_SMALL"));
        assertThat(maxPax(1011)).isNull();

        update(1011, edit("$.maxPax", 8)).andExpect(status().isOk());
        assertThat(maxPax(1011)).isEqualTo(8);
    }

    @Test
    @DisplayName("최대 인원이 빈 출발건은 예약이 많아도 고객 달력·관리자 목록에서 예약 가능이고 남은 자리는 null")
    void unlimitedIsBookable() throws Exception {
        // 1014: 12-08 출발, 정원 10·예약 10(꽉 참) → 최대 인원을 비운다
        jdbcTemplate.update("update travel_departure set max_pax = null where id = 1014");

        mockMvc.perform(get("/api/products/101/departures?month=2026-12"))
                .andExpect(jsonPath("$.data[?(@.id == 1014)].bookable", contains(true)))
                .andExpect(jsonPath("$.data[?(@.id == 1014)].remainingPax", contains(nullValue())));
        mockMvc.perform(get("/api/admin/departures?productId=101&month=2026-12"))
                .andExpect(jsonPath("$.data[?(@.id == 1014)].bookable", contains(true)))
                .andExpect(jsonPath("$.data[?(@.id == 1014)].maxPax", contains(nullValue())))
                .andExpect(jsonPath("$.data[?(@.id == 1014)].remainingPax", contains(nullValue())));
    }

    /** DB에 저장된 최대 인원(비었으면 null). */
    Integer maxPax(long id) {
        return jdbcTemplate.queryForObject("select max_pax from travel_departure where id = ?", Integer.class, id);
    }

    @Test
    @DisplayName("수정이 커밋되기 전에 같은 출발건에 좌석을 잡으면 기다렸다가 잡는다 — 수정이 예약 인원을 옛 값으로 덮지 않는다")
    void updateWhileOccupying() throws Exception {
        AdminDepartureSaveRequest request =
                jsonMapper.readValue(edit("$.maxPax", 18), AdminDepartureSaveRequest.class);
        CountDownLatch updated = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);

        // A: 1011을 수정하고(예약 5를 읽음) 커밋하기 전에 멈춘다
        CompletableFuture<Void> a = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                    adminDepartureService.update(1011, request, 9001);
                    updated.countDown();
                    try {
                        commit.await();
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                }));
        assertThat(updated.await(10, TimeUnit.SECONDS)).isTrue();

        // B: 그사이 같은 출발건에 2석을 잡는다(좌석 메서드는 예약 트랜잭션 안에서만 부른다 — MANDATORY)
        CompletableFuture<Void> b = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(
                        tx -> departureSeatService.occupySeats(1011L, 2)));
        boolean bWaited = waitsForLock(b);
        commit.countDown();
        a.get(10, TimeUnit.SECONDS);
        b.get(10, TimeUnit.SECONDS);

        assertThat(bWaited).as("B는 A의 잠금을 기다린다").isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "select reserved_pax from travel_departure where id = 1011", Integer.class))
                .as("A의 수정 뒤 B의 2석이 더해진다").isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject(
                "select max_pax from travel_departure where id = 1011", Integer.class)).isEqualTo(18);
    }

    /** task가 DB 잠금을 기다리는 상태가 되면 true, 기다리지 않고 끝나면 false(5초 넘게 둘 다 아니면 false). */
    boolean waitsForLock(CompletableFuture<Void> task) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (task.isDone()) {
                return false;
            }
            Integer waiting = jdbcTemplate.queryForObject(
                    "select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
                    Integer.class);
            if (waiting > 0) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    @Test
    @DisplayName("지난 출발건·행사취소 출발건은 409 DEPARTURE_NOT_EDITABLE, 없는 출발건은 404")
    void notEditable() throws Exception {
        update(1016, edit("$.maxPax", 20))      // 11-30 출발, 이미 지남
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_EDITABLE"));

        jdbcTemplate.update("update travel_departure set status = 'CANCELLED' where id = 1011");
        update(1011, edit("$.maxPax", 20))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_EDITABLE"));

        update(9999, edit("$.maxPax", 20)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("출발 당일(12-01) 출발건은 출발일·귀국일을 바꾸면 409이고 날짜는 그대로, 날짜를 두면 다른 칸은 고친다. 내일 출발건은 날짜를 바꾼다")
    void sameDayDateChange() throws Exception {
        // 1001: 12-01 출발·12-03 귀국(오늘 출발)
        String sameDay = JsonPath.parse(VALID)
                .set("$.departureDate", "2026-12-01")
                .set("$.returnDate", "2026-12-03")
                .set("$.bookingDeadline", null)
                .jsonString();

        update(1001, JsonPath.parse(sameDay).set("$.returnDate", "2026-12-04").jsonString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_EDITABLE"));
        update(1001, JsonPath.parse(sameDay).set("$.departureDate", "2026-12-02").jsonString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_EDITABLE"));
        assertThat(jdbcTemplate.queryForList(
                "select departure_date::text || '~' || return_date::text from travel_departure where id = 1001", String.class))
                .containsExactly("2026-12-01~2026-12-03");

        update(1001, JsonPath.parse(sameDay).set("$.maxPax", 30).jsonString())
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("select max_pax from travel_departure where id = 1001", Integer.class))
                .isEqualTo(30);

        // 1019: 12-02 출발(내일) → 하루 미루기
        update(1019, JsonPath.parse(VALID)
                .set("$.departureDate", "2026-12-03")
                .set("$.returnDate", "2026-12-05")
                .set("$.bookingDeadline", null)
                .jsonString())
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("select departure_date::text from travel_departure where id = 1019", String.class))
                .isEqualTo("2026-12-03");
    }

    @Test
    @DisplayName("수정도 입력 검사는 등록과 같다 — 정가 ≤ 판매가면 400, 가격은 그대로")
    void updateInvalid() throws Exception {
        update(1011, edit("$.prices[0].listPrice", 100))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("prices[0].listPrice")));
        mockMvc.perform(get("/api/admin/departures/1011"))
                .andExpect(jsonPath("$.data.prices.length()").value(3));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 수정도 403")
    void updateCustomer() throws Exception {
        update(1011, edit("$.maxPax", 18)).andExpect(status().isForbidden());
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        create(VALID).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 403이고 출발건은 늘지 않는다")
    void customer() throws Exception {
        int before = departureCount();
        create(VALID).andExpect(status().isForbidden());
        assertThat(departureCount()).isEqualTo(before);
    }
}
