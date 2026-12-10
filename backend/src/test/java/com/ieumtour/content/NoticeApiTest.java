package com.ieumtour.content;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
@Sql("/content/notices.sql")
class NoticeApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("공개 공지만 서버 정렬과 기본 페이지 크기 10으로 조회한다")
    void listsOnlyPublicNoticesInFixedOrder() throws Exception {
        mvc.perform(get("/api/notices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 103, 104, 106, 105, 107)))
                .andExpect(jsonPath("$.data.content[0].title").value("(시험) 같은 시각의 상단고정 공지"))
                .andExpect(jsonPath("$.data.content[0].createdAt").value("2026-11-22T10:00:00+09:00"))
                .andExpect(jsonPath("$.data.content[0].contentHtml").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.page.size").value(10))
                .andExpect(jsonPath("$.data.page.number").value(0))
                .andExpect(jsonPath("$.data.page.totalElements").value(7))
                .andExpect(jsonPath("$.data.page.totalPages").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknownField,asc", "id,asc", ""})
    @DisplayName("공개 공지 목록은 sort 요청값이 있으면 400을 반환한다")
    void rejectsClientSorting(String sort) throws Exception {
        mvc.perform(get("/api/notices").param("sort", sort))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("sort"));
    }

    @Test
    @DisplayName("공개 공지 목록을 5개씩 나누고 페이지 크기는 최대 100으로 제한한다")
    void paginatesPublicNotices() throws Exception {
        mvc.perform(get("/api/notices").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(102, 101, 103, 104, 106)))
                .andExpect(jsonPath("$.data.page.totalPages").value(2));

        mvc.perform(get("/api/notices").param("size", "5").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(105, 107)))
                .andExpect(jsonPath("$.data.page.number").value(1))
                .andExpect(jsonPath("$.data.page.totalElements").value(7));

        mvc.perform(get("/api/notices").param("size", "101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.size").value(100));
    }

    @Test
    @DisplayName("아주 큰 페이지 번호는 공개 공지 개수와 빈 목록을 반환한다")
    void returnsEmptyPageForLargeOffset() throws Exception {
        mvc.perform(get("/api/notices").param("page", "2147483647"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", empty()))
                .andExpect(jsonPath("$.data.page.totalElements").value(7));
    }

    @Test
    @DisplayName("숨긴 공지만 있으면 빈 목록을 반환한다")
    void returnsEmptyPageWhenAllNoticesAreHidden() throws Exception {
        jdbc.update("update notice set visible = false where visible");

        mvc.perform(get("/api/notices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", empty()))
                .andExpect(jsonPath("$.data.page.totalElements").value(0))
                .andExpect(jsonPath("$.data.page.totalPages").value(0));
    }

    @Test
    @DisplayName("공개 공지 상세는 본문 HTML을 포함한다")
    void returnsPublicNoticeDetail() throws Exception {
        mvc.perform(get("/api/notices/{id}", 102))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "success": true,
                          "error": null,
                          "data": {
                            "id": 102,
                            "title": "(시험) 같은 시각의 상단고정 공지",
                            "pinned": true,
                            "createdAt": "2026-11-22T10:00:00+09:00",
                            "contentHtml": "<p>상담 시간 확인용 공지입니다.</p>"
                          }
                        }
                        """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(longs = {108, 109, 999})
    @DisplayName("숨긴 공지와 없는 공지는 같은 404를 반환한다")
    void returnsNotFoundForHiddenOrMissingNotice(long id) throws Exception {
        mvc.perform(get("/api/notices/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("NOTICE_NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value("공지를 찾을 수 없습니다."));
    }
}
