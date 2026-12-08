package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.PASSWORD;
import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.loginRequest;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/**
 * 관리자 세션의 절대 수명 — 로그인한 지 12시간이 지나면 그 사이 계속 썼어도 세션이 끝난다(docs/api/member.md 1.1, 이슈 #169).
 * 시험 시계를 옮겨 본다. MockMvc의 세션은 30분 유휴 만료가 없어, 시계를 옮기는 것만으로 「그 사이 계속 썼다」와 같다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, AdminLoginApiTest.CountingEncoderConfig.class})
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class AdminSessionLifetimeTest {

    static final String NEW_PASSWORD = "new-password-2026";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MovableClock clock;

    @Autowired
    JsonMapper jsonMapper;

    /** 같은 시험 문맥을 쓰는 다른 시험이 옮겨 둔 시계에서 시작하지 않게, 앞뒤로 되돌린다. */
    @BeforeEach
    @AfterEach
    void reset() {
        clock.reset();
    }

    @Test
    @DisplayName("로그인한 지 12시간이 되기 직전까지는 관리자 API가 되고, 12시간이 되면 그 사이 계속 썼어도 401이며 세션이 끝난다")
    void sessionEndsTwelveHoursAfterLogin() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        me(session).andExpect(status().isOk());
        clock.advance(Duration.ofHours(6));
        me(session).andExpect(status().isOk());
        clock.advance(Duration.ofHours(6).minusSeconds(1));
        me(session).andExpect(status().isOk());

        clock.advance(Duration.ofSeconds(1));
        me(session).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        assertThat(session.isInvalid()).as("절대 수명이 지난 세션은 서버에서 끝낸다").isTrue();
    }

    @Test
    @DisplayName("12시간이 지난 세션으로 CSRF 값을 맞춰 보낸 비밀번호 바꾸기는 401이고, 비밀번호는 바뀌지 않는다")
    void writeAfterLifetimeIsRejected() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        clock.advance(Duration.ofHours(12));
        change(session, PASSWORD, NEW_PASSWORD).andExpect(status().isUnauthorized());
        mockMvc.perform(loginRequest(mockMvc, "test-super", PASSWORD)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("자기 비밀번호를 바꿔도 로그인 시각을 이어받아, 처음 로그인한 지 12시간이 되면 세션이 끝난다")
    void passwordChangeKeepsLoginTime() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        clock.advance(Duration.ofHours(6));
        change(session, PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
        me(session).andExpect(status().isOk());

        clock.advance(Duration.ofHours(6));
        me(session).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("절대 수명으로 세션이 끝난 뒤 다시 로그인하면 그때부터 새로 12시간을 쓴다")
    void loginAgainStartsNewLifetime() throws Exception {
        MockHttpSession first = login(mockMvc, "test-super");
        clock.advance(Duration.ofHours(12));
        me(first).andExpect(status().isUnauthorized());

        MockHttpSession second = login(mockMvc, "test-super");
        me(second).andExpect(status().isOk());
        clock.advance(Duration.ofHours(12).minusSeconds(1));
        me(second).andExpect(status().isOk());
    }

    /** 이 세션으로 내 정보를 부른다. */
    ResultActions me(MockHttpSession session) throws Exception {
        return mockMvc.perform(get("/api/admin/me").session(session));
    }

    /** 이 세션으로 CSRF 값을 맞춰 비밀번호 바꾸기를 보낸다. */
    ResultActions change(MockHttpSession session, String currentPassword, String newPassword) throws Exception {
        String body = jsonMapper.writeValueAsString(
                Map.of("currentPassword", currentPassword, "newPassword", newPassword));
        return mockMvc.perform(withCsrf(mockMvc, put("/api/admin/me/password")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }
}
