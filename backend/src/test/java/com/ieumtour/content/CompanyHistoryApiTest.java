package com.ieumtour.content;

import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class CompanyHistoryApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("비회원도 회사 연혁을 표시 순서와 ID 순으로 조회하고, 월을 비운 항목은 null을 받는다")
    @Sql(statements = """
            insert into company_history (id, year, month, content, display_order) values
            (603, 2026, 9, '고객 상담 시작', 20),
            (602, 2026, 3, '첫 여행 상품 출시', 10),
            (601, 2025, null, '회사 설립', 10);
            """)
    void listsCompanyHistoriesInDisplayOrder() throws Exception {
        mvc.perform(get("/api/company-histories"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "success": true,
                          "data": [
                            {"id": 601, "year": 2025, "month": null, "content": "회사 설립"},
                            {"id": 602, "year": 2026, "month": 3, "content": "첫 여행 상품 출시"},
                            {"id": 603, "year": 2026, "month": 9, "content": "고객 상담 시작"}
                          ],
                          "error": null
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("회사 연혁이 없으면 빈 배열을 반환한다")
    void returnsEmptyWhenNoCompanyHistoryExists() throws Exception {
        mvc.perform(get("/api/company-histories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", empty()));
    }
}
