package com.ieumtour.product;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * 고객 화면의 상품 API(docs/api/product.md 2장)를 진짜 PostgreSQL로 시험한다.
 * 데이터: {@code product/fixtures.sql} (클래스마다 한 번 넣고 끝나면 지운다 — {@code @Nested}를 쓰면 안쪽 클래스마다 다시 넣어 번호가 겹친다), 시계: 2026-12-01 12:00 한국 시간({@link FixedClockConfig}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/product/fixtures.sql", executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = "/product/cleanup.sql", executionPhase = AFTER_TEST_CLASS)
class ProductApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    /** GET 을 보내고 200·success 를 확인한다. */
    ResultActions getOk(String url) throws Exception {
        return mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    /** 검색어는 주소에 직접 쓰지 않고 param 으로 넘긴다 — 빈칸·%가 주소 모양에 맞게 바뀌어 서버에 그대로 닿는다. */
    ResultActions searchOk(String q) throws Exception {
        return mockMvc.perform(get("/api/products").param("q", q))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @Transactional
    @DisplayName("로그인 없이 메인을 열고 표시할 내용이 없으면 세 목록을 모두 비워 보낸다")
    void mainEmpty() throws Exception {
        jdbc.update("update travel_product set visible = false");

        getOk("/api/main")
                .andExpect(jsonPath("$.data.collections", empty()))
                .andExpect(jsonPath("$.data.upcomingDepartures", empty()))
                .andExpect(jsonPath("$.data.notices", empty()));
    }

    @Test
    @Transactional
    @DisplayName("메인은 공개 상품이 있는 노출 묶음만 순서와 번호로 정렬하고, 같은 상품도 여러 묶음에 표시한다")
    void mainCollections() throws Exception {
        collectionFixtures();
        jdbc.update("insert into product_collection (id, name, display_order) values (806, '여름', 1), (805, '봄', 1)");
        jdbc.update("insert into product_collection_item (collection_id, product_id, display_order) values (806, 101, 1), (805, 101, 1)");

        getOk("/api/main")
                .andExpect(jsonPath("$.data.collections[*].id", contains(805, 806, 802)))
                .andExpect(jsonPath("$.data.collections[*].name", contains("봄", "여름", "지역 추천")))
                .andExpect(jsonPath("$.data.collections[2].products[*].id", contains(106, 101, 102)))
                .andExpect(jsonPath("$.data.collections[2].products[1].thumbnailUrl").value("https://cdn.test/101/t1.jpg"))
                .andExpect(jsonPath("$.data.collections[2].products[1].minPrice").value(450000))
                .andExpect(jsonPath("$.data.collections[2].products[1].nextDepartureDate").value("2026-12-02"))
                .andExpect(jsonPath("$.data.collections[2].products[1].guaranteed").value(true));
    }

    @Test
    @Transactional
    @DisplayName("묶음 맨 앞의 숨김·준비중 상품을 거른 뒤 연결 순서대로 여덟 개까지 담는다")
    void mainCollectionLimit() throws Exception {
        collectionFixtures();
        addMainProducts();
        jdbc.update("""
                insert into product_collection_item (collection_id, product_id, display_order)
                select 802, id, id from travel_product where id >= 201
                """);

        getOk("/api/main")
                .andExpect(jsonPath("$.data.collections[0].products[*].id", contains(106, 101, 102, 201, 202, 203, 204, 205)))
                .andExpect(jsonPath("$.data.collections[0].products[3].minPrice").value(nullValue()));
    }

    @Test
    @Transactional
    @DisplayName("예약 가능한 오늘부터 30일 뒤까지 상품별 첫 출발만 담고, 정원이 없으면 남은 자리도 없다")
    void mainUpcomingDates() throws Exception {
        jdbc.update("""
                insert into travel_departure (id, product_id, departure_date, return_date, min_pax, max_pax, booking_deadline, status)
                values (1031, 103, '2026-12-01', '2026-12-02', 1, null, '2026-12-01 13:00+09', 'GUARANTEED'),
                       (1062, 106, '2026-12-31', '2027-01-04', 1, 12, null, 'OPEN')
                """);
        jdbc.update("insert into departure_price (departure_id, age_type, price) values (1031, 'ADULT', 7000), (1062, 'ADULT', 50000)");

        getOk("/api/main")
                .andExpect(jsonPath("$.data.upcomingDepartures[*].departureId", contains(1031, 1019, 1021, 1062)))
                .andExpect(jsonPath("$.data.upcomingDepartures[0].remainingPax").value(nullValue()))
                .andExpect(jsonPath("$.data.upcomingDepartures[0].status").value("GUARANTEED"))
                .andExpect(jsonPath("$.data.upcomingDepartures[1].remainingPax").value(20))
                .andExpect(jsonPath("$.data.upcomingDepartures[1].thumbnailUrl").value("https://cdn.test/101/t1.jpg"))
                .andExpect(jsonPath("$.data.upcomingDepartures[1].adultPrice").value(600000))
                .andExpect(jsonPath("$.data.upcomingDepartures[2].startTime").value("10:00"));

        jdbc.update("update travel_departure set departure_date = '2027-01-01' where id = 1062");
        jdbc.update("update travel_departure set reserved_pax = max_pax where id = 1019");
        getOk("/api/main")
                .andExpect(jsonPath("$.data.upcomingDepartures[*].departureId", contains(1031, 1011, 1021)));
    }

    @Test
    @Transactional
    @DisplayName("같은 상품의 여러 출발건을 하나로 고른 뒤 출발일과 시작 시각 순으로 여덟 건을 보낸다")
    void mainUpcomingLimit() throws Exception {
        addMainProducts();
        jdbc.update("""
                insert into travel_departure (id, product_id, departure_date, return_date, start_time, min_pax, status)
                select id, id, '2026-12-20', '2026-12-20', time '15:00' - (id - 201) * interval '1 hour', 1, 'OPEN'
                from travel_product where id >= 201
                """);
        jdbc.update("insert into departure_price (departure_id, age_type, price) select id, 'ADULT', 1000 from travel_departure where id between 201 and 208");

        getOk("/api/main")
                .andExpect(jsonPath("$.data.upcomingDepartures[*].productId", contains(101, 208, 207, 206, 205, 204, 203, 202)));
    }

    /** 묶음과 출발건의 개수 제한을 확인할 공개 상품 여덟 개를 넣는다. */
    private void addMainProducts() {
        jdbc.update("""
                insert into travel_product (id, product_code, category_id, name, product_type, region_type,
                                            nights, days, default_min_pax, deposit_type, deposit_amount, balance_due_days, status)
                select n, 'MAIN-' || n, 11, '당일 여행 ' || n, 'PACKAGE', 'DOMESTIC', 0, 1, 1, 'FIXED', 0, 0, 'ON_SALE'
                from generate_series(201, 208) n
                """);
    }

    @Test
    @Transactional
    @DisplayName("메인 공지는 숨긴 글을 제외하고 고정 글부터 등록이 늦은 순으로 다섯 개까지 보낸다")
    void mainNotices() throws Exception {
        jdbc.update("""
                insert into notice (id, title, content_html, pinned, visible, created_at)
                select n, '공지 ' || n, '본문', n in (1, 7), n <> 7, date '2026-11-01' + n
                from generate_series(1, 7) n
                """);

        getOk("/api/main")
                .andExpect(jsonPath("$.data.notices[*].id", contains(1, 6, 5, 4, 3)))
                .andExpect(jsonPath("$.data.notices[0].pinned").value(true))
                .andExpect(jsonPath("$.data.notices[0].title").value("공지 1"))
                .andExpect(jsonPath("$.data.notices[0].contentHtml").doesNotExist());
    }

    @Test
    @DisplayName("보이는 카테고리만 2단계 나무로, 노출순서대로. 숨긴 상위의 하위도 빠진다")
    void visibleTree() throws Exception {
        getOk("/api/categories")
                .andExpect(jsonPath("$.data[*].id", contains(1, 3)))
                .andExpect(jsonPath("$.data[0].children[*].name", contains("화성", "제주")))
                .andExpect(jsonPath("$.data[0].children[0].children", empty()))
                .andExpect(jsonPath("$.data[1].children", empty()));
    }

    @Test
    @Transactional
    @DisplayName("기획전 메뉴는 노출 묶음을 순서와 번호로 정렬하고, 보이는 상품이 없는 묶음도 포함한다")
    void visibleCollectionMenu() throws Exception {
        collectionFixtures();

        getOk("/api/collections")
                .andExpect(jsonPath("$.data[*].id", contains(802, 801, 804)))
                .andExpect(jsonPath("$.data[*].name", contains("지역 추천", "상품 숨김", "빈 기획전")));
    }

    @Test
    @Transactional
    @DisplayName("기획전 목록은 보이는 상품을 묶음 순서와 연결 번호로 정렬한 뒤 쪽을 나눈다")
    void collectionOrderAndPaging() throws Exception {
        collectionFixtures();

        getOk("/api/products?collectionId=802&page=0&size=2")
                .andExpect(jsonPath("$.data.content[*].id", contains(106, 101)))
                .andExpect(jsonPath("$.data.page.totalElements").value(3));
        getOk("/api/products?collectionId=802&page=1&size=2")
                .andExpect(jsonPath("$.data.content[*].id", contains(102)))
                .andExpect(jsonPath("$.data.page.totalElements").value(3));
    }

    @Test
    @Transactional
    @DisplayName("묶음 조건에 지역과 출발월을 함께 적용한다")
    void collectionCombinesWithOtherFilters() throws Exception {
        collectionFixtures();

        getOk("/api/products?collectionId=802&categoryId=1&month=2027-01")
                .andExpect(jsonPath("$.data.content[*].id", contains(101)))
                .andExpect(jsonPath("$.data.content[0].minPrice").value(520000));
    }

    @Test
    @Transactional
    @DisplayName("묶음에서 명시 정렬을 고르면 동점 상품끼리는 기존 상품 추천순을 유지한다")
    void explicitCollectionSortKeepsProductTieBreaker() throws Exception {
        collectionFixtures();
        jdbc.update("update departure_price set price = ? where departure_id = ?", 450000L, 1061L);

        getOk("/api/products?collectionId=802&sort=minPrice,asc")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 106)))
                .andExpect(jsonPath("$.data.content[1].minPrice").value(450000))
                .andExpect(jsonPath("$.data.content[2].minPrice").value(450000));
    }

    @ParameterizedTest
    @ValueSource(longs = {801, 803, 804, 999999})
    @Transactional
    @DisplayName("숨김·없는 묶음과 공개 상품이 없는 묶음은 200과 빈 목록을 돌려준다")
    void unavailableCollectionIsEmpty(long collectionId) throws Exception {
        collectionFixtures();

        getOk("/api/products?collectionId=" + collectionId)
                .andExpect(jsonPath("$.data.content", empty()))
                .andExpect(jsonPath("$.data.page.totalElements").value(0));
    }

    /** 노출 여부, 상품 노출 여부, 묶음·연결의 동순위 정렬을 시험할 데이터를 넣는다. */
    private void collectionFixtures() {
        jdbc.update("""
                insert into product_collection (id, name, display_order, visible) values
                    (801, '상품 숨김', 5, true),
                    (802, '지역 추천', 2, true),
                    (803, '숨김 기획전', 1, false),
                    (804, '빈 기획전', 5, true)
                """);
        jdbc.update("""
                insert into product_collection_item (id, collection_id, product_id, display_order) values
                    (8101, 802, 106, 1),
                    (8102, 802, 101, 1),
                    (8103, 802, 102, 2),
                    (8104, 802, 104, 0),
                    (8105, 802, 105, 0),
                    (8106, 801, 104, 0),
                    (8107, 803, 101, 0)
                """);
    }

    @Test
    @DisplayName("보이는 상품만 추천순(노출순서)으로. 최저가·다음 출발일은 예약할 수 있는 출발건으로 계산한다")
    void defaultList() throws Exception {
        getOk("/api/products")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 103, 106)))
                .andExpect(jsonPath("$.data.page.totalElements").value(4))
                .andExpect(jsonPath("$.data.page.size").value(20))
                // 101: 마감·정원·예약마감·지난 출발건을 빼면 1019(60만)·1011(50만)·1012(45만, 출발확정)·1017(52만)
                .andExpect(jsonPath("$.data.content[1].minPrice").value(450000))
                .andExpect(jsonPath("$.data.content[1].nextDepartureDate").value("2026-12-02"))
                .andExpect(jsonPath("$.data.content[1].guaranteed").value(true))
                .andExpect(jsonPath("$.data.content[1].thumbnailUrl").value("https://cdn.test/101/t1.jpg"))
                .andExpect(jsonPath("$.data.content[1].regionType").value("DOMESTIC"))
                // 102: 그림이 없다, 출발확정 출발건이 없다
                .andExpect(jsonPath("$.data.content[0].thumbnailUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.content[0].guaranteed").value(false))
                // 103: 출발건이 없어도 목록에 나온다
                .andExpect(jsonPath("$.data.content[2].minPrice").value(nullValue()))
                .andExpect(jsonPath("$.data.content[2].nextDepartureDate").value(nullValue()));
    }

    @Test
    @DisplayName("상품 유형과 30일 이내 예약 가능한 출발 조건을 함께 적용한다")
    void routeFilters() throws Exception {
        getOk("/api/products?productType=ACTIVITY")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 103)))
                .andExpect(jsonPath("$.data.content[*].productType", contains("ACTIVITY", "ACTIVITY")));
        getOk("/api/products?productType=PACKAGE&soon=true")
                .andExpect(jsonPath("$.data.content[*].id", contains(101)))
                .andExpect(jsonPath("$.data.content[0].minPrice").value(450000));
        getOk("/api/products?soon=true&month=2027-01")
                .andExpect(jsonPath("$.data.content", empty()));
    }

    @Test
    @Transactional
    @DisplayName("곧 출발은 30일째 예약 가능 출발건까지 포함하고 31일째 출발건을 최저가에서 뺀다")
    void soonUsesInclusiveThirtyDayWindow() throws Exception {
        jdbc.update("""
                update travel_departure
                set departure_date = '2026-12-31', return_date = '2027-01-04', booking_deadline = null
                where id = 1061
                """);
        jdbc.update("""
                update travel_departure
                set departure_date = '2027-01-01', return_date = '2027-01-03', booking_deadline = null
                where id = 1017
                """);
        jdbc.update("update departure_price set price = 100000 where departure_id = 1017");

        getOk("/api/products?soon=true")
                .andExpect(jsonPath("$.data.content[?(@.id == 106)].nextDepartureDate", contains("2026-12-31")))
                .andExpect(jsonPath("$.data.content[?(@.id == 101)].minPrice", contains(450000)));
    }

    @Test
    @DisplayName("month 를 보내면 그 달의 출발건으로 다시 계산하고, 그런 출발건이 없는 상품은 뺀다")
    void listByMonth() throws Exception {
        getOk("/api/products?month=2027-01")
                .andExpect(jsonPath("$.data.content[*].id", contains(101, 106)))
                .andExpect(jsonPath("$.data.content[0].minPrice").value(520000))
                .andExpect(jsonPath("$.data.content[0].nextDepartureDate").value("2027-01-12"))
                .andExpect(jsonPath("$.data.content[0].guaranteed").value(false))
                .andExpect(jsonPath("$.data.content[1].guaranteed").value(true));
    }

    @Test
    @DisplayName("출발일을 보내면 해당 날짜의 예약 가능한 상품과 가격만 돌려준다")
    void listByDate() throws Exception {
        getOk("/api/products?date=2027-01-12")
                .andExpect(jsonPath("$.data.content[*].id", contains(101)))
                .andExpect(jsonPath("$.data.content[0].minPrice").value(520000))
                .andExpect(jsonPath("$.data.content[0].nextDepartureDate").value("2027-01-12"));
        getOk("/api/products?date=2027-01-12&returnDate=2027-01-14")
                .andExpect(jsonPath("$.data.content[*].id", contains(101)));
        getOk("/api/products?date=2027-01-12&returnDate=2027-01-15")
                .andExpect(jsonPath("$.data.content", empty()));
        getOk("/api/products?date=2027-01-12&month=2026-12")
                .andExpect(jsonPath("$.data.content", empty()));
        getOk("/api/products?date=2027-01-12&departureStatus=GUARANTEED")
                .andExpect(jsonPath("$.data.content", empty()));
        mockMvc.perform(get("/api/products?date=2027-02-30"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("상품 목록의 달이 네 자리 연도와 두 자리 월 형식이 아니면 입력 오류를 돌려준다")
    void rejectsInvalidListMonth() throws Exception {
        for (String month : new String[] {"+10000-01", "-4713-01", "2026-1", "2026-13"}) {
            mockMvc.perform(get("/api/products").param("month", month))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("month")));
        }
    }

    @Test
    @DisplayName("departureStatus=GUARANTEED 는 출발확정이면서 예약할 수 있는 출발건이 있는 상품만, 그 출발건으로 계산")
    void guaranteedOnly() throws Exception {
        getOk("/api/products?departureStatus=GUARANTEED")
                .andExpect(jsonPath("$.data.content[*].id", contains(101, 106)))
                .andExpect(jsonPath("$.data.content[0].nextDepartureDate").value("2026-12-15"));
    }

    @Test
    @DisplayName("departureStatus 는 GUARANTEED 만 받는다")
    void otherDepartureStatus() throws Exception {
        mockMvc.perform(get("/api/products?departureStatus=OPEN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("categoryId 는 그 카테고리와 하위 카테고리의 상품")
    void category() throws Exception {
        getOk("/api/products?categoryId=1").andExpect(jsonPath("$.data.content[*].id", contains(102, 101)));
    }

    @Test
    @DisplayName("q 는 상품명·지역·상품코드에서 대소문자 없이 찾고, 앞뒤 빈칸은 지운다")
    void keyword() throws Exception {
        searchOk(" 제주 ").andExpect(jsonPath("$.data.content[*].id", contains(101)));
        searchOk("hs-1").andExpect(jsonPath("$.data.content[*].id", contains(102)));
        searchOk("오사카").andExpect(jsonPath("$.data.content[*].id", contains(106)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"테마", "골프", "허니문"})
    @Transactional
    @DisplayName("테마 단어를 상품명·지역·상품코드에서 찾고, 검색어가 있으면 두 조건을 모두 적용한다")
    void listByTheme(String word) throws Exception {
        jdbc.update("update travel_product set name = ? where id = 101", "제주 " + word + " 여행");
        jdbc.update("update travel_product set country_region = ? where id = 102", "화성 " + word + " 지구");
        jdbc.update("update travel_product set product_code = ? where id = 103", "ZZ-" + word + "-103");

        getOk("/api/products?theme=true")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 103)));
        // J는 제주(JJ-101)와 일본(JP-106)에 공통이고, 그중 제주만 테마 상품이다.
        getOk("/api/products?theme=true&q=J")
                .andExpect(jsonPath("$.data.content[*].id", contains(101)));
        getOk("/api/products?theme=false&q=J")
                .andExpect(jsonPath("$.data.content[*].id", contains(101, 106)));
        getOk("/api/products?theme=false")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 103, 106)));
    }

    @Test
    @DisplayName("q 의 % 는 글자 그대로 찾는다")
    void keywordWithPercent() throws Exception {
        searchOk("0%").andExpect(jsonPath("$.data.content[*].id", contains(103)));
    }

    @Test
    @DisplayName("daysFrom·daysTo 는 양 끝을 포함한 여행 일수 범위")
    void days() throws Exception {
        getOk("/api/products?daysFrom=2&daysTo=3").andExpect(jsonPath("$.data.content[*].id", contains(101, 103)));
    }

    @Test
    @DisplayName("최저가순은 최저가가 없는 상품을 오름차순·내림차순 모두 맨 뒤에 둔다")
    void sortByMinPrice() throws Exception {
        getOk("/api/products?sort=minPrice,asc")
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 106, 103)));
        getOk("/api/products?sort=minPrice,desc")
                .andExpect(jsonPath("$.data.content[*].id", contains(106, 101, 102, 103)));
    }

    @Test
    @DisplayName("출발일순")
    void sortByNextDepartureDate() throws Exception {
        getOk("/api/products?sort=nextDepartureDate,asc")
                .andExpect(jsonPath("$.data.content[*].id", contains(101, 102, 106, 103)));
    }

    @Test
    @DisplayName("명세에 없는 정렬은 400")
    void unknownSort() throws Exception {
        mockMvc.perform(get("/api/products?sort=name,asc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("쪽 나누기: page 는 0부터")
    void paging() throws Exception {
        getOk("/api/products?page=1&size=3")
                .andExpect(jsonPath("$.data.content[*].id", contains(106)))
                .andExpect(jsonPath("$.data.page.number").value(1))
                .andExpect(jsonPath("$.data.page.totalElements").value(4))
                .andExpect(jsonPath("$.data.page.totalPages").value(2));
    }

    @Test
    @DisplayName("내용·이미지(대표 먼저)·일정(일차 순)·예약금 규칙·예약할 수 있는 달")
    void detail() throws Exception {
        getOk("/api/products/101")
                .andExpect(jsonPath("$.data.productCode").value("JJ-101"))
                .andExpect(jsonPath("$.data.categoryId").value(11))
                .andExpect(jsonPath("$.data.minPrice").value(450000))
                .andExpect(jsonPath("$.data.depositType").value("FIXED"))
                .andExpect(jsonPath("$.data.depositAmount").value(100000))
                .andExpect(jsonPath("$.data.depositRate").value(nullValue()))
                .andExpect(jsonPath("$.data.highlightsHtml").value("<ul><li>오름</li></ul>"))
                .andExpect(jsonPath("$.data.detailHtml").value(nullValue()))
                .andExpect(jsonPath(
                        "$.data.images[*].fileUrl",
                        contains(
                                "https://cdn.test/101/t1.jpg",
                                "https://cdn.test/101/t2.jpg",
                                "https://cdn.test/101/g.jpg")))
                .andExpect(jsonPath("$.data.images[0].imageType").value("THUMBNAIL"))
                .andExpect(jsonPath("$.data.itineraries[*].dayNo", contains(1, 2)))
                .andExpect(jsonPath("$.data.itineraries[0].hotel").value("성산 호텔"))
                .andExpect(jsonPath("$.data.departureMonths", contains("2026-12", "2027-01")))
                .andExpect(jsonPath("$.data.singleRoomOption").hasJsonPath())
                .andExpect(jsonPath("$.data.singleRoomOption").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 50_000, 100_000_000})
    @Transactional
    @DisplayName("공개 1인실은 같은 상품의 옵션 번호·이름·단가를 그대로 돌려준다 — 무료는 null이 아니다")
    void detailSingleRoomOption(long price) throws Exception {
        jdbc.update("""
                insert into product_option (id, product_id, option_type, name, price, visible)
                values (501, 101, 'SINGLE_ROOM', '1인실 추가', ?, true)
                """, price);

        getOk("/api/products/101")
                .andExpect(jsonPath("$.data.singleRoomOption.optionId").value(501))
                .andExpect(jsonPath("$.data.singleRoomOption.name").value("1인실 추가"))
                .andExpect(jsonPath("$.data.singleRoomOption.price").value(price))
                .andExpect(jsonPath("$.data.singleRoomOption.visible").doesNotHaveJsonPath());
        getOk("/api/products/102")
                .andExpect(jsonPath("$.data.singleRoomOption").hasJsonPath())
                .andExpect(jsonPath("$.data.singleRoomOption").value(nullValue()));
    }

    @Test
    @Transactional
    @DisplayName("숨긴 1인실은 null이며 다시 노출하면 기존 옵션 번호와 바뀐 가격을 돌려준다")
    void detailSingleRoomVisibility() throws Exception {
        jdbc.update("""
                insert into product_option (id, product_id, option_type, name, price, visible)
                values (501, 101, 'SINGLE_ROOM', '1인실 추가', 50000, false)
                """);

        getOk("/api/products/101")
                .andExpect(jsonPath("$.data.singleRoomOption").hasJsonPath())
                .andExpect(jsonPath("$.data.singleRoomOption").value(nullValue()));

        jdbc.update("update product_option set visible = true, price = 60000 where id = 501");
        getOk("/api/products/101")
                .andExpect(jsonPath("$.data.singleRoomOption.optionId").value(501))
                .andExpect(jsonPath("$.data.singleRoomOption.price").value(60000));

        jdbc.update("update product_option set visible = false where id = 501");
        getOk("/api/products/101")
                .andExpect(jsonPath("$.data.singleRoomOption").hasJsonPath())
                .andExpect(jsonPath("$.data.singleRoomOption").value(nullValue()));
    }

    @Test
    @Transactional
    @DisplayName("공개 1인실을 설정해도 숨김·준비중·없는 상품은 404 PRODUCT_NOT_FOUND")
    void detailNotVisible() throws Exception {
        jdbc.update("""
                insert into product_option (product_id, option_type, name, price, visible)
                values (104, 'SINGLE_ROOM', '1인실 추가', 50000, true),
                       (105, 'SINGLE_ROOM', '1인실 추가', 50000, true)
                """);
        for (long id : new long[] {104, 105, 999}) {
            mockMvc.perform(get("/api/products/" + id))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"))
                    .andExpect(jsonPath("$.error.message").value("판매가 끝났거나 없는 상품입니다."));
        }
    }

    @Test
    @DisplayName("한 달 치 보이는 출발건(준비·지난 출발일 제외)을 출발일 순으로, 예약 가능 여부와 남은 자리를 계산해")
    void departuresOfMonth() throws Exception {
        getOk("/api/products/101/departures?month=2026-12")
                .andExpect(jsonPath("$.data[*].id", contains(1001, 1019, 1015, 1013, 1014, 1011, 1010, 1012)))
                .andExpect(
                        jsonPath("$.data[*].bookable", contains(false, true, false, false, false, true, false, true)))
                .andExpect(jsonPath("$.data[*].remainingPax", contains(20, 20, 20, 20, 0, 15, 0, 10)))
                .andExpect(jsonPath("$.data[3].status").value("CLOSED"))
                .andExpect(jsonPath("$.data[5].returnDate").value("2026-12-12"))
                .andExpect(jsonPath("$.data[5].flightInfo").value("가는 편 07:30 김포 출발"))
                .andExpect(jsonPath("$.data[5].startTime").value(nullValue()))
                .andExpect(jsonPath("$.data[5].bookingDeadline").value(nullValue()))
                .andExpect(jsonPath("$.data[5].prices[*].ageType", contains("ADULT", "CHILD", "INFANT")))
                .andExpect(jsonPath("$.data[5].prices[0].price").value(500000))
                .andExpect(jsonPath("$.data[5].prices[0].ageRuleText").value("만 12세 이상"))
                .andExpect(jsonPath("$.data[5].prices[1].ageRuleText").value(nullValue()));
    }

    @Test
    @DisplayName("시각은 HH:mm, 날짜+시각은 +09:00 이 붙은 모양 (docs/api/README.md 3.4)")
    void timeFormats() throws Exception {
        getOk("/api/products/101/departures?month=2027-01")
                .andExpect(jsonPath("$.data[0].departureDate").value("2027-01-12"))
                .andExpect(jsonPath("$.data[0].startTime").value("09:30"))
                .andExpect(jsonPath("$.data[0].bookingDeadline").value("2027-01-05T18:00:00+09:00"));
    }

    @Test
    @DisplayName("같은 날 회차는 시작 시각 순")
    void sameDaySlots() throws Exception {
        getOk("/api/products/102/departures?month=2026-12")
                .andExpect(jsonPath("$.data[*].startTime", contains("10:00", "14:00")));
    }

    @Test
    @DisplayName("출발건이 없는 달은 빈 목록")
    void emptyMonth() throws Exception {
        getOk("/api/products/101/departures?month=2027-03").andExpect(jsonPath("$.data", empty()));
    }

    @Test
    @DisplayName("보이지 않는 상품은 404")
    void departuresNotVisible() throws Exception {
        mockMvc.perform(get("/api/products/105/departures?month=2026-12"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("month 가 없거나 모양이 틀리면 400")
    void badMonth() throws Exception {
        mockMvc.perform(get("/api/products/101/departures")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/101/departures?month=2026-13"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("출발일 달이 네 자리 연도·두 자리 월이 아니면 DB 조회 전에 month 칸 오류를 돌려준다 (#114)")
    void rejectsInvalidDepartureMonth() throws Exception {
        for (String month : new String[] {"+10000-01", "-4713-01", "2026-1", "2026-13"}) {
            mockMvc.perform(get("/api/products/101/departures").param("month", month))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("month")));
        }
    }
}
