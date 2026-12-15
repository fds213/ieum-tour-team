package com.ieumtour.content;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
@Sql({"/member/fixtures.sql", "/content/notices.sql"})
class AdminNoticeApiTest {

    private static final String URL = "/api/admin/notices";

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("관리자 공지 목록과 상세는 로그인하지 않으면 401, 일반 사용자는 403이다")
    void requiresAdmin() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/{id}", 108)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).with(user("고객").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/{id}", 108).with(user("고객").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("공개·숨김 공지를 상단고정, 등록 시각, ID 내림차순으로 조회한다")
    void listsAllNoticesInFixedOrder() throws Exception {
        mvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(108, 102, 101, 109, 103, 104, 106, 105, 107)))
                .andExpect(jsonPath("$.data.content[0].title").value("(시험) 숨긴 상단고정 공지"))
                .andExpect(jsonPath("$.data.content[0].pinned").value(true))
                .andExpect(jsonPath("$.data.content[0].visible").value(false))
                .andExpect(jsonPath("$.data.content[0].createdAt").value("2026-12-02T10:00:00+09:00"))
                .andExpect(jsonPath("$.data.content[0].contentHtml").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.content[1].visible").value(true))
                .andExpect(jsonPath("$.data.page.size").value(20))
                .andExpect(jsonPath("$.data.page.number").value(0))
                .andExpect(jsonPath("$.data.page.totalElements").value(9));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("요청한 페이지를 읽고 범위를 지난 페이지는 전체 건수와 빈 목록을 반환한다")
    void paginatesNotices() throws Exception {
        mvc.perform(get(URL).param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(104, 106, 105, 107)))
                .andExpect(jsonPath("$.data.page.size").value(5))
                .andExpect(jsonPath("$.data.page.number").value(1))
                .andExpect(jsonPath("$.data.page.totalElements").value(9))
                .andExpect(jsonPath("$.data.page.totalPages").value(2));

        mvc.perform(get(URL).param("page", "2147483647").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", empty()))
                .andExpect(jsonPath("$.data.page.totalElements").value(9));
    }

    @ParameterizedTest
    @CsvSource({"page, -1", "size, 0", "size, 101", "sort, 'id,asc'", "sort, ''"})
    @WithLoginAdmin
    @DisplayName("페이지 범위를 벗어나거나 정렬을 보내면 해당 칸의 400 오류를 반환한다")
    void rejectsInvalidListParameters(String field, String value) throws Exception {
        mvc.perform(get(URL).param(field, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("숨긴 공지는 관리자 상세에서만 조회할 수 있고, 없는 공지는 404다")
    void readsHiddenNoticeOnlyFromAdminApi() throws Exception {
        mvc.perform(get(URL + "/{id}", 108))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "success": true,
                          "error": null,
                          "data": {
                            "id": 108,
                            "title": "(시험) 숨긴 상단고정 공지",
                            "pinned": true,
                            "visible": false,
                            "createdAt": "2026-12-02T10:00:00+09:00",
                            "contentHtml": "<p>숨긴 공지</p>"
                          }
                        }
                        """, JsonCompareMode.STRICT));

        mvc.perform(get("/api/notices/{id}", 108)).andExpect(status().isNotFound());
        mvc.perform(get(URL + "/{id}", 999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOTICE_NOT_FOUND"));
    }
}
