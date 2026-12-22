package com.ieumtour.product;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** 명단 파일(A-25)은 인쇄 명단과 같은 시험용 예약을 쓴다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/product/roster-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureRosterFileApiTest {

    private static final String URL = "/api/admin/departures/{id}/roster/file";
    private static final String HEADER = "번호,일행,예약상태,이름,구분,생년월일,성별,휴대폰,예약자,예약자 휴대폰,요청사항,객실,1인실";
    private static final String CSV_HEADER = "\uFEFF" + HEADER + "\r\n";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    @DisplayName("기본 엑셀은 예약번호 없이 13칸에 활성 여행자만 신청 순으로 담고 같은 일행의 번호와 1인실 수량을 반복한다")
    void xlsxRoster() throws Exception {
        addSingleRooms();
        jdbc.update("update reservation set customer_request = '창가' where id = 8001");
        try (var book = xlsx(1019)) {
            assertThat(book.getNumberOfSheets()).isEqualTo(2);
            assertThat(book.getSheetName(0)).isEqualTo("명단");
            assertThat(book.getSheetName(1)).isEqualTo("출발·숙소");
            Sheet roster = book.getSheetAt(0);
            assertThat(roster.getLastRowNum()).isEqualTo(5);
            assertRow(roster, 0, (Object[]) HEADER.split(","));
            assertRow(roster, 1, 1, 1, "예약확정", "김이음", "성인", LocalDate.parse("1990-03-01"), "여",
                    "010-1234-5678", "김이음", "010-1234-5678", "창가", null, 2);
            assertRow(roster, 2, 2, 1, "예약확정", "김하늘", "성인", LocalDate.parse("1988-07-15"), "남",
                    "010-1234-5679", "김이음", "010-1234-5678", "창가", null, 2);
            assertRow(roster, 3, 3, 2, "취소요청", "정요청", "성인", LocalDate.parse("1995-12-12"), "남",
                    "010-5555-6666", "정요청", "010-5555-6666", null, null, null);
            assertRow(roster, 4, 4, 3, "예약접수", "이바다", "성인", LocalDate.parse("1985-11-20"), "남",
                    "010-222-9012", "이바다", "010-222-9012", null, null, null);
            assertRow(roster, 5, 5, 3, "예약접수", "이솔", "아동", LocalDate.parse("2018-05-05"), "여",
                    "010-222-9012", "이바다", "010-222-9012", null, null, null);
        }
    }

    @Test
    @DisplayName("CSV는 취소·거절과 다른 출발건을 빼고 같은 13칸과 일행 순서로 BOM부터 마지막 CRLF까지 쓴다")
    void csvRoster() throws Exception {
        addSingleRooms();
        assertThat(csv(1019)).isEqualTo(CSV_HEADER
                + "1,1,예약확정,김이음,성인,1990-03-01,여,010-1234-5678,김이음,010-1234-5678,,,2\r\n"
                + "2,1,예약확정,김하늘,성인,1988-07-15,남,010-1234-5679,김이음,010-1234-5678,,,2\r\n"
                + "3,2,취소요청,정요청,성인,1995-12-12,남,010-5555-6666,정요청,010-5555-6666,,,\r\n"
                + "4,3,예약접수,이바다,성인,1985-11-20,남,010-222-9012,이바다,010-222-9012,,,\r\n"
                + "5,3,예약접수,이솔,아동,2018-05-05,여,010-222-9012,이바다,010-222-9012,,,\r\n");
    }

    @Test
    @DisplayName("같은 예약에 다른 상품의 옵션 행이 섞여도 여행자 수와 이 상품의 1인실 수량은 그대로다")
    void unrelatedOption() throws Exception {
        addSingleRooms();
        // 표의 제약만으로는 예약의 상품과 옵션의 상품이 같은지 검사하지 않는다.
        jdbc.update("""
                insert into product_option (id, product_id, option_type, name, price)
                values (902, 102, 'SINGLE_ROOM', '1인실 추가', 30000)
                """);
        jdbc.update("""
                insert into reservation_option (reservation_id, option_id, name, qty, price)
                values (8001, 902, '1인실 추가', 1, 30000)
                """);
        try (var book = xlsx(1019)) {
            Sheet roster = book.getSheetAt(0);
            assertThat(roster.getLastRowNum()).isEqualTo(5);
            assertThat(roster.getRow(1).getCell(12).getNumericCellValue()).isEqualTo(2);
            assertThat(roster.getRow(2).getCell(12).getNumericCellValue()).isEqualTo(2);
        }
    }

    @Test
    @DisplayName("출발·숙소에는 한국 시각과 활성 예약 수를 적고 일차 순으로 날짜·숙소·식사를 담는다")
    void itinerary() throws Exception {
        jdbc.update("update travel_departure set flight_info = '=교통' where id = 1019");
        jdbc.update("update product_itinerary set meal_breakfast = '한식', meal_lunch = '자유', meal_dinner = '석식' where id = 2");
        try (var book = xlsx(1019)) {
            Sheet info = book.getSheetAt(1);
            assertRow(info, 0, "상품명", "제주 오름 3일");
            assertRow(info, 1, "상품코드", "JJ-101");
            assertRow(info, 2, "출발일", LocalDate.parse("2026-12-02"));
            assertRow(info, 3, "귀국일", LocalDate.parse("2026-12-04"));
            assertRow(info, 4, "항공·교통", "=교통");
            assertRow(info, 5, "활성 예약 수", 3);
            assertRow(info, 6, "여행자 수", 5);
            assertRow(info, 7, "받은 시각", "2026-12-01 12:00");
            assertThat(info.getRow(8).getPhysicalNumberOfCells()).isZero();
            assertRow(info, 9, "일차", "날짜", "제목", "숙소", "아침", "점심", "저녁");
            assertRow(info, 10, 1, LocalDate.parse("2026-12-02"), "첫째 날", "성산 호텔", "한식", "자유", "석식");
            assertRow(info, 11, 2, LocalDate.parse("2026-12-03"), "둘째 날", null, null, null, null);
        }
    }

    @Test
    @DisplayName("활성 여행자가 없으면 두 형식에 칸 이름만 남고 출발·숙소는 인원 0으로 채운다. 일정이 없으면 10행에서 끝난다")
    void emptyRoster() throws Exception {
        jdbc.update("update reservation set status = 'CANCELLED' where departure_id = 1019 and status <> 'REJECTED'");
        for (int id : new int[]{1019, 1022}) {
            assertThat(csv(id)).isEqualTo(CSV_HEADER);
            try (var book = xlsx(id)) {
                assertThat(book.getSheetAt(0).getLastRowNum()).isZero();
                assertRow(book.getSheetAt(0), 0, (Object[]) HEADER.split(","));
                Sheet info = book.getSheetAt(1);
                assertRow(info, 1, "상품코드", id == 1019 ? "JJ-101" : "HS-102");
                assertRow(info, 5, "활성 예약 수", 0);
                assertRow(info, 6, "여행자 수", 0);
                assertRow(info, 9, "일차", "날짜", "제목", "숙소", "아침", "점심", "저녁");
                assertThat(info.getLastRowNum()).isEqualTo(id == 1019 ? 11 : 9);
            }
        }
    }

    @Test
    @DisplayName("수식처럼 보이는 이름과 요청사항을 엑셀은 문자열로, CSV는 작은따옴표를 붙인 뒤 감싸서 쓴다")
    void formulas() throws Exception {
        jdbc.update("update reservation_traveler set name = '=1+1' where id = 8101");
        jdbc.update("update reservation_traveler set name = '  =2' where id = 8102");
        jdbc.update("update reservation set booker_name = ?, customer_request = ? where id = 8001", "\n=3", "＝\"가,나\"");
        try (var book = xlsx(1019)) {
            for (int i = 1; i <= 2; i++) {
                Row row = book.getSheetAt(0).getRow(i);
                assertText(row.getCell(3), i == 1 ? "=1+1" : "  =2");
                assertText(row.getCell(8), "\n=3");
                assertText(row.getCell(10), "＝\"가,나\"");
            }
        }
        assertThat(csv(1019)).contains(",'=1+1,", ",'  =2,", ",\"'\n=3\",", ",\"'＝\"\"가,나\"\"\",,\r\n");
    }

    @Test
    @DisplayName("빈 형식은 엑셀이다. 두 형식의 네 머리글과 상품코드의 빗금·따옴표를 바꾼 UTF-8 이름을 보낸다")
    void headers() throws Exception {
        jdbc.update("update travel_product set product_code = ? where id = 101", "A/\"한-1");
        for (String format : new String[]{"", "xlsx", "csv"}) {
            String extension = format.isEmpty() ? "xlsx" : format;
            mockMvc.perform(get(URL, 1019).param("format", format))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(format.equals("csv") ? "text/csv; charset=UTF-8" : XLSX))
                    .andExpect(header().string("Content-Disposition", startsWith("attachment;")))
                    .andExpect(header().string("Content-Disposition", containsString("filename=")))
                    .andExpect(header().string("Content-Disposition", containsString(
                            "filename*=UTF-8''%EB%AA%85%EB%8B%A8_A__%ED%95%9C-1_20261202." + extension)))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        }
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("받을 때마다 관리자·출발건 번호와 형식·줄 수만 INFO로 한 줄 남기고 이름과 연락처는 남기지 않는다")
    void accessLog(CapturedOutput output) throws Exception {
        csv(1019);
        try (var book = xlsx(1013)) {
            assertThat(book.getNumberOfSheets()).isEqualTo(2);
        }
        assertThat(output.getAll()).doesNotContain("김이음", "김하늘", "01012345678", "010-1234-5678");
        var logs = output.getAll().lines().filter(line -> line.contains("명단 받기")).toList();
        assertThat(logs).hasSize(2).allSatisfy(line -> assertThat(line).contains("INFO"));
        assertThat(logs.get(0)).endsWith("명단 받기 adminId=9001 departureId=1019 format=csv rows=5");
        assertThat(logs.get(1)).endsWith("명단 받기 adminId=9001 departureId=1013 format=xlsx rows=0");
    }

    @Test
    @DisplayName("알 수 없는 형식이나 0 이하의 출발건 번호는 400과 해당 칸 오류, 없는 출발건은 404 JSON이다")
    void invalidRequest() throws Exception {
        for (String format : new String[]{"pdf", "XLSX", " "}) {
            mockMvc.perform(get(URL, 1019).param("format", format))
                    .andExpect(status().isBadRequest()).andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("format")));
        }
        mockMvc.perform(get(URL, 0)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("id")));
        mockMvc.perform(get(URL, 999999)).andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않고 명단 파일을 받으면 401 JSON으로 거절한다")
    void anonymous() throws Exception {
        mockMvc.perform(get(URL, 1019)).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("일반 사용자가 명단 파일을 받으면 403 JSON으로 거절한다")
    void customer() throws Exception {
        mockMvc.perform(get(URL, 1019).param("format", "csv")).andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    /** 첫 일행과 취소·거절 예약이 고른 1인실이다. 신청 뒤 상품 옵션을 숨기고 이름을 바꾼 경우다. */
    private void addSingleRooms() {
        jdbc.update("""
                insert into product_option (id, product_id, option_type, name, price, visible)
                values (901, 101, 'SINGLE_ROOM', '독실', 60000, false)
                """);
        jdbc.update("""
                insert into reservation_option (reservation_id, option_id, name, qty, price)
                values (8001, 901, '1인실 추가', 2, 50000),
                       (8002, 901, '1인실 추가', 1, 50000),
                       (8004, 901, '1인실 추가', 1, 50000)
                """);
    }

    /** 형식을 생략한 응답을 엑셀로 다시 연다. */
    private XSSFWorkbook xlsx(int id) throws Exception {
        byte[] bytes = mockMvc.perform(get(URL, id)).andExpect(status().isOk()).andExpect(content().contentType(XLSX))
                .andReturn().getResponse().getContentAsByteArray();
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    /** BOM까지 비교할 수 있게 CSV 바이트를 UTF-8로 읽는다. */
    private String csv(int id) throws Exception {
        return new String(mockMvc.perform(get(URL, id).param("format", "csv")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray(), UTF_8);
    }

    /** 칸 수와 값뿐 아니라 실제 엑셀 셀 종류와 날짜 표시 형식까지 확인한다. */
    private static void assertRow(Sheet sheet, int index, Object... expected) {
        Row row = sheet.getRow(index);
        assertThat(row.getLastCellNum()).isEqualTo((short) expected.length);
        for (int i = 0; i < expected.length; i++) {
            Cell cell = row.getCell(i);
            switch (expected[i]) {
                case null -> assertThat(cell.getCellType()).isEqualTo(CellType.BLANK);
                case Integer n -> {
                    assertThat(cell.getCellType()).isEqualTo(CellType.NUMERIC);
                    assertThat(DateUtil.isCellDateFormatted(cell)).isFalse();
                    assertThat(cell.getNumericCellValue()).isEqualTo(n.doubleValue());
                }
                case LocalDate day -> {
                    assertThat(cell.getCellType()).isEqualTo(CellType.NUMERIC);
                    assertThat(DateUtil.isCellDateFormatted(cell)).isTrue();
                    assertThat(cell.getCellStyle().getDataFormatString()).isEqualTo("yyyy-mm-dd");
                    assertThat(cell.getLocalDateTimeCellValue().toLocalDate()).isEqualTo(day);
                }
                default -> assertText(cell, expected[i].toString());
            }
        }
    }

    /** 수식이나 계산 결과가 아닌 원문 문자열인지 확인한다. */
    private static void assertText(Cell cell, String expected) {
        assertThat(cell.getCellType()).isEqualTo(CellType.STRING);
        assertThat(cell.getStringCellValue()).isEqualTo(expected);
    }
}
