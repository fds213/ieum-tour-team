package com.ieumtour.member;

import static com.ieumtour.member.AdminPasswordChangeApiTest.SESSION_CONTEXT;
import static com.ieumtour.member.AdminPasswordChangeApiTest.invalidField;
import static com.ieumtour.support.AdminLogin.PASSWORD;
import static com.ieumtour.support.AdminLogin.PASSWORD_HASH;
import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.loginRequest;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.AdminLoginApiTest.CountingPasswordEncoder;
import com.ieumtour.member.AdminPasswordChangeApiTest.WhileHeld;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * 관리자 계정 관리(docs/api/member.md A-47·1.5·1.7, 구조는 이슈 #47 3, 일은 이슈 #53). 요청은 시험용 관리자 9001이 실제 로그인한 세션으로
 * 보낸다. 로그인 시험과 같은 설정이라 시험 문맥을 같이 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, AdminLoginApiTest.CountingEncoderConfig.class})
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
@ExtendWith(OutputCaptureExtension.class)
class AdminUserApiTest {

    /** 임시 비밀번호의 꼴 — 12자, 헷갈리는 글자(0·O·1·l·I) 없는 영문 대소문자·숫자(member.md 1.4). */
    static final String TEMPORARY_PASSWORD = "[A-HJ-NP-Za-km-z2-9]{12}";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DataSource dataSource;

    @Autowired
    MovableClock clock;

    @Autowired
    CountingPasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper jsonMapper;

    MockHttpSession admin;

    @BeforeEach
    void setUp() throws Exception {
        clock.reset();
        admin = login(mockMvc, "test-super");
    }

    @Test
    @DisplayName("목록은 사용 중지까지 모든 계정을 번호 순으로 주고, 지금 잠긴 계정에만 풀리는 시각이 있으며, 비밀번호 해시는 없다")
    void list() throws Exception {
        jdbcTemplate.update("update admin_user set locked_until = ? where id = 9002", at(Duration.ofMinutes(5)));
        jdbcTemplate.update("update admin_user set locked_until = ? where id = 9003", at(Duration.ofMinutes(-1)));

        mockMvc.perform(get("/api/admin/admin-users").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[0].id").value(9001))
                .andExpect(jsonPath("$.data[0].loginId").value("test-super"))
                .andExpect(jsonPath("$.data[0].name").value("시험 관리자"))
                .andExpect(jsonPath("$.data[0].role").value("SUPER"))
                .andExpect(jsonPath("$.data[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.data[0].lockedUntil").isEmpty())
                .andExpect(jsonPath("$.data[0].passwordChangeRequired").value(false))
                .andExpect(jsonPath("$.data[0].lastLoginAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data[0].createdAt", containsString("+09:00")))
                .andExpect(jsonPath("$.data[1].lockedUntil").value("2026-12-01T12:05:00+09:00"))
                .andExpect(jsonPath("$.data[1].lastLoginAt").isEmpty())
                .andExpect(jsonPath("$.data[2].status").value("DISABLED"))
                .andExpect(jsonPath("$.data[2].lockedUntil").isEmpty())
                .andExpect(jsonPath("$.data[3].passwordChangeRequired").value(true))
                .andExpect(jsonPath("$.data[4].role").value("PRODUCT"))
                .andExpect(jsonPath("$.data[0].passwordHash").doesNotExist())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("$2a$"));
    }

    @Test
    @DisplayName("계정을 추가하면 앞뒤 빈칸을 지운 아이디·이름의 SUPER·사용 중·임시 비밀번호 계정이 생기고, 임시 비밀번호는 저장되지 않는 응답에 한 번만(id·아이디·임시 비밀번호 세 칸만) 오며 DB에는 해시만, 로그에는 남지 않는다. 그 비밀번호로 로그인하면 바꾸기 전 상태다")
    void create(CapturedOutput output) throws Exception {
        String body = create(admin, "  park_01 ", " 박담당 ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data.loginId").value("park_01"))
                .andExpect(jsonPath("$.data.temporaryPassword").value(matchesPattern(TEMPORARY_PASSWORD)))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("$2a$").doesNotContain("passwordHash");
        long id = jsonMapper.readTree(body).at("/data/id").asLong();
        String temporaryPassword = jsonMapper.readTree(body).at("/data/temporaryPassword").asString();

        Map<String, Object> row = jdbcTemplate.queryForMap("select * from admin_user where id = ?", id);
        assertThat(row.get("login_id")).isEqualTo("park_01");
        assertThat(row.get("name")).isEqualTo("박담당");
        assertThat(row.get("role")).isEqualTo("SUPER");
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("password_change_required")).isEqualTo(true);
        assertThat(expiresAt(id)).isEqualTo(FixedClockConfig.NOW.plus(Duration.ofHours(24)));
        assertThat(row.get("failed_login_count")).isEqualTo(0);
        assertThat(row.get("session_version")).isEqualTo(0);
        assertThat(row.get("created_by")).isEqualTo(9001L);
        assertThat(row.get("updated_by")).isEqualTo(9001L);
        String hash = (String) row.get("password_hash");
        assertThat(hash).isNotEqualTo(temporaryPassword).startsWith("$2a$");
        assertThat(passwordEncoder.matches(temporaryPassword, hash)).isTrue();

        mockMvc.perform(get("/api/admin/admin-users").session(admin))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain(temporaryPassword));
        MockHttpSession created = loginWith("park_01", temporaryPassword);
        mockMvc.perform(get("/api/admin/me").session(created))
                .andExpect(jsonPath("$.data.passwordChangeRequired").value(true));
        assertThat(output.getAll()).doesNotContain(temporaryPassword);
    }

    @Test
    @DisplayName("계정 추가의 아이디·이름(제어 문자 포함)이 규칙에 어긋나면 400 INVALID_INPUT, 이미 있는 아이디(사용 중지된 계정 것·빈칸을 지우면 같은 것 포함)면 409이고, 계정이 생기지 않는다")
    void createRejected() throws Exception {
        String loginIdRule = "영문 소문자로 시작하고, 영문 소문자·숫자·_·-로 4–30자를 입력해 주세요.";
        invalidField(create(admin, "Park", "박담당"), "loginId", loginIdRule);
        invalidField(create(admin, "1park", "박담당"), "loginId", loginIdRule);
        invalidField(create(admin, "par", "박담당"), "loginId", loginIdRule);
        invalidField(create(admin, "p".repeat(31), "박담당"), "loginId", loginIdRule);
        invalidField(create(admin, "park 01", "박담당"), "loginId", loginIdRule);
        invalidField(create(admin, null, "박담당"), "loginId", "아이디를 입력해 주세요.");
        invalidField(create(admin, "park", "   "), "name", "이름을 입력해 주세요.");
        invalidField(create(admin, "park", "가".repeat(31)), "name", "이름은 30자 이하로 입력해 주세요.");
        invalidField(create(admin, "park", "박\n담당"), "name", "이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.");
        invalidField(create(admin, "park", "박\u0000담당"), "name", "이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.");
        invalidField(create(admin, "park", "박\u0085담당"), "name", "이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.");
        invalidField(create(admin, "park", "박\u2028담당"), "name", "이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.");
        create(admin, "test-disabled", "박담당")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADMIN_USER_LOGIN_ID_DUPLICATE"));
        create(admin, " test-super ", "박담당")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADMIN_USER_LOGIN_ID_DUPLICATE"));
        assertThat(jdbcTemplate.queryForObject("select count(*) from admin_user", Integer.class)).isEqualTo(5);

        create(admin, "p".repeat(30), "가".repeat(30)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("비밀번호를 초기화하면 새 임시 비밀번호가 한 번만 오고 해시만 남으며, 틀린 횟수 0·잠금 풀림·바꾸기 전 상태·판 번호 1 올림이다. 그 관리자의 세션은 401, 예전 비밀번호는 안 되고, 로그에는 남지 않는다")
    void resetPassword(CapturedOutput output) throws Exception {
        MockHttpSession target = login(mockMvc, "test-super2");
        jdbcTemplate.update("update admin_user set failed_login_count = 3, locked_until = ? where id = 9002",
                at(Duration.ofMinutes(5)));

        String body = reset(admin, 9002)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data.id").value(9002))
                .andExpect(jsonPath("$.data.loginId").value("test-super2"))
                .andExpect(jsonPath("$.data.temporaryPassword").value(matchesPattern(TEMPORARY_PASSWORD)))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("$2a$").doesNotContain("passwordHash");
        String temporaryPassword = jsonMapper.readTree(body).at("/data/temporaryPassword").asString();

        Map<String, Object> row = row(9002);
        assertThat(row.get("password_change_required")).isEqualTo(true);
        assertThat(expiresAt(9002)).isEqualTo(FixedClockConfig.NOW.plus(Duration.ofHours(24)));
        assertThat(row.get("failed_login_count")).isEqualTo(0);
        assertThat(row.get("locked_until")).isNull();
        assertThat(row.get("session_version")).isEqualTo(1);
        assertThat(row.get("updated_by")).isEqualTo(9001L);
        assertThat(passwordEncoder.matches(temporaryPassword, (String) row.get("password_hash"))).isTrue();

        mockMvc.perform(get("/api/admin/me").session(target)).andExpect(status().isUnauthorized());
        mockMvc.perform(loginRequest(mockMvc, "test-super2", PASSWORD)).andExpect(status().isUnauthorized());
        MockHttpSession again = loginWith("test-super2", temporaryPassword);
        mockMvc.perform(get("/api/admin/me").session(again))
                .andExpect(jsonPath("$.data.passwordChangeRequired").value(true));
        assertThat(output.getAll()).doesNotContain(temporaryPassword);

        reset(admin, 9003).andExpect(status().isOk());
        assertThat(row(9003).get("password_change_required")).as("사용 중지된 계정도 초기화한다").isEqualTo(true);
    }

    @Test
    @DisplayName("임시 비밀번호는 24시간만 쓴다: 초기화·계정 추가로 받은 것은 23시간 뒤에는 로그인되고, 24시간·25시간에는 맞아도 LOGIN_FAILED이며 맞든 틀리든 틀린 횟수가 늘지 않는다. 다시 초기화하면 앞의 것은 안 되고 새 것이 그때부터 24시간 로그인된다")
    void temporaryPasswordExpires() throws Exception {
        String resetPassword = temporaryPassword(reset(admin, 9002));
        String createdPassword = temporaryPassword(create(admin, "park_01", "박담당"));
        long createdId = jdbcTemplate.queryForObject("select id from admin_user where login_id = 'park_01'", Long.class);

        clock.advance(Duration.ofHours(23));
        loginWith("test-super2", resetPassword);
        loginWith("park_01", createdPassword);

        for (int hours = 24; hours <= 25; hours++) {
            clock.advance(Duration.ofHours(1));
            loginFails("test-super2", resetPassword);
            loginFails("test-super2", "wrong-password");
            loginFails("park_01", createdPassword);
            loginFails("park_01", "wrong-password");
        }
        assertThat(row(9002).get("failed_login_count")).as("기간이 지난 뒤에는 세지 않는다").isEqualTo(0);
        assertThat(row(createdId).get("failed_login_count")).isEqualTo(0);

        // 시간을 옮긴 뒤 다시 로그인한 관리자가 초기화한다 — 처음 세션의 수명과 상관없이 보려고.
        MockHttpSession later = login(mockMvc, "test-super");
        String again = temporaryPassword(reset(later, 9002));
        assertThat(expiresAt(9002)).isEqualTo(clock.instant().plus(Duration.ofHours(24)));
        loginFails("test-super2", resetPassword);
        clock.advance(Duration.ofHours(23));
        loginWith("test-super2", again);
        clock.advance(Duration.ofHours(1));
        loginFails("test-super2", again);
    }

    @Test
    @DisplayName("API로 사용 중지하면 판 번호가 오르고 그 관리자의 세션은 401이다. 다시 사용으로 바꾸면 판 번호·틀린 횟수·잠금은 그대로이고, 예전 세션은 사용 중지 뒤 한 번도 부르지 않은 것까지 401이며, 잠금이 풀린 뒤 새로 로그인하면 된다")
    void disableThenEnable() throws Exception {
        MockHttpSession used = login(mockMvc, "test-super2");
        MockHttpSession untouched = login(mockMvc, "test-super2");
        jdbcTemplate.update("update admin_user set failed_login_count = 2 where id = 9002");

        changeStatus(admin, 9002, "DISABLED").andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertThat(row(9002)).containsEntry("status", "DISABLED")
                .containsEntry("session_version", 1)
                .containsEntry("updated_by", 9001L);
        mockMvc.perform(get("/api/admin/admin-users").session(used)).andExpect(status().isUnauthorized());
        mockMvc.perform(loginRequest(mockMvc, "test-super2", PASSWORD)).andExpect(status().isUnauthorized());

        jdbcTemplate.update("update admin_user set locked_until = ? where id = 9002", at(Duration.ofMinutes(5)));
        changeStatus(admin, 9002, "ACTIVE").andExpect(status().isOk());
        assertThat(row(9002)).containsEntry("status", "ACTIVE")
                .containsEntry("session_version", 1)
                .containsEntry("failed_login_count", 2);
        assertThat(jdbcTemplate.queryForObject("select locked_until from admin_user where id = 9002", OffsetDateTime.class)
                        .toInstant())
                .as("다시 사용은 잠금을 풀지 않는다")
                .isEqualTo(FixedClockConfig.NOW.plus(Duration.ofMinutes(5)));
        mockMvc.perform(get("/api/admin/admin-users").session(untouched)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/admin-users").session(used)).andExpect(status().isUnauthorized());
        clock.advance(Duration.ofMinutes(6));
        mockMvc.perform(get("/api/admin/admin-users").session(login(mockMvc, "test-super2")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("이미 그 상태로 바꾸면 아무것도 바꾸지 않고 성공이다. 자기 계정은 409 SELF_CHANGE, 없는 계정은 404, 상태가 없거나 모르는 값·숫자(순번)면 400이다")
    void statusEdges() throws Exception {
        Map<String, Object> disabledBefore = row(9003);
        Map<String, Object> activeBefore = row(9002);
        changeStatus(admin, 9003, "DISABLED").andExpect(status().isOk());
        changeStatus(admin, 9002, "ACTIVE").andExpect(status().isOk());
        assertThat(row(9003)).isEqualTo(disabledBefore);
        assertThat(row(9002)).isEqualTo(activeBefore);

        changeStatus(admin, 9001, "DISABLED")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADMIN_USER_SELF_CHANGE"));
        reset(admin, 9001)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADMIN_USER_SELF_CHANGE"));
        changeStatus(admin, 99999, "DISABLED")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ADMIN_USER_NOT_FOUND"));
        reset(admin, 99999)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ADMIN_USER_NOT_FOUND"));
        invalidField(changeStatus(admin, 9002, null), "status", "바꿀 상태를 골라 주세요.");
        for (String body : List.of("{\"status\":\"LOCKED\"}", "{\"status\":1}", "{\"status\":\"1\"}")) {
            mockMvc.perform(withCsrf(mockMvc, patch("/api/admin/admin-users/9002/status")
                            .session(admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        assertThat(row(9002)).containsEntry("status", "ACTIVE");
        assertThat(row(9001)).containsEntry("status", "ACTIVE").containsEntry("session_version", 0);
    }

    @Test
    @DisplayName("두 관리자가 서로를 사용 중지하는 요청이 세션 확인을 지나 행 잠금에서 겹치면, 하나만 성공하고 다른 하나는 409 ADMIN_USER_LAST_ACTIVE이며 둘 가운데 하나만 사용 중지된다")
    void mutualDisable() throws Exception {
        MockHttpSession other = login(mockMvc, "test-super2");
        List<String> responses = sendWhileHeld(
                "select id from admin_user where id = 9001 for update",
                held -> {},
                statusRequest(admin, 9002, "DISABLED"),
                statusRequest(other, 9001, "DISABLED"));

        assertThat(responses).filteredOn(response -> response.startsWith("200 ")).hasSize(1);
        assertThat(responses).filteredOn(response -> response.startsWith("409 "))
                .singleElement().asString().contains("ADMIN_USER_LAST_ACTIVE");
        assertThat(jdbcTemplate.queryForList(
                        "select status from admin_user where id in (9001, 9002) order by status", String.class))
                .containsExactly("ACTIVE", "DISABLED");
    }

    @Test
    @DisplayName("요청한 관리자의 행을 기다리는 사이 그 관리자가 초기화(판 번호가 오름)되면, 차례가 와도 대상을 바꾸지 않고 401로 세션을 끝낸다")
    void requesterChangedWhileWaiting() throws Exception {
        List<String> responses = sendWhileHeld(
                "select id from admin_user where id = 9001 for update",
                held -> held.executeUpdate("update admin_user set session_version = session_version + 1 where id = 9001"),
                withCsrf(mockMvc, post("/api/admin/admin-users/9002/password-reset").session(admin)));

        assertThat(responses).singleElement().asString().startsWith("401 ").contains("\"code\":\"UNAUTHORIZED\"");
        assertThat(row(9002)).containsEntry("password_hash", PASSWORD_HASH).containsEntry("session_version", 0);
        assertThat(admin.isInvalid()).as("세션을 끝냈다").isTrue();
    }

    @Test
    @DisplayName("요청한 관리자의 행을 기다리는 사이 같은 세션의 비밀번호 바꾸기가 먼저 끝나 새 판 번호를 세션에 저장했으면, 401로 끝내지 않고 새 번호로 한 번만 처리한다(초기화의 판 번호는 1만 오르고 응답의 임시 비밀번호가 저장된 해시와 맞다)")
    void sameSessionPasswordChangeWhileWaiting() throws Exception {
        // 비밀번호 바꾸기가 한 일을 그대로 한다: 행을 잡은 채 판 번호를 올리고, 세션에 새 판 번호를 저장한다.
        List<String> responses = sendWhileHeld(
                "select id from admin_user where id = 9001 for update",
                held -> {
                    held.executeUpdate("update admin_user set session_version = session_version + 1 where id = 9001");
                    admin.setAttribute(SESSION_CONTEXT, storedLogin(1));
                },
                withCsrf(mockMvc, post("/api/admin/admin-users/9002/password-reset").session(admin)));

        String response = responses.getFirst();
        assertThat(response).startsWith("200 ");
        String temporaryPassword = jsonMapper.readTree(response.substring(4)).at("/data/temporaryPassword").asString();
        assertThat(row(9002)).containsEntry("session_version", 1).containsEntry("updated_by", 9001L);
        assertThat(passwordEncoder.matches(temporaryPassword, (String) row(9002).get("password_hash"))).isTrue();
        mockMvc.perform(get("/api/admin/admin-users").session(admin)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("요청한 관리자의 행을 기다리는 사이 그 관리자가 초기화되고 같은 세션에서 임시 비밀번호로 다시 로그인했으면, 새 로그인 정보로 다시 해도 403 ADMIN_PASSWORD_CHANGE_REQUIRED이고 대상은 그대로다")
    void temporaryPasswordReloginWhileWaiting() throws Exception {
        List<String> responses = sendWhileHeld(
                "select id from admin_user where id = 9001 for update",
                held -> {
                    // 초기화가 남기는 상태 그대로 — 임시 비밀번호와 그때부터 24시간의 기간(member.md 1.4).
                    held.executeUpdate("update admin_user set session_version = session_version + 1,"
                            + " password_change_required = true,"
                            + " temporary_password_expires_at = '2026-12-02 12:00:00+09' where id = 9001");
                    admin.setAttribute(SESSION_CONTEXT, storedLogin(1));
                },
                statusRequest(admin, 9002, "DISABLED"));

        assertThat(responses).singleElement().asString()
                .startsWith("403 ").contains("ADMIN_PASSWORD_CHANGE_REQUIRED");
        assertThat(row(9002)).containsEntry("status", "ACTIVE").containsEntry("session_version", 0);
    }

    @Test
    @DisplayName("같은 아이디를 다른 관리자가 먼저 넣고 아직 끝내지 않았으면, 기다렸다가 그쪽이 끝난 뒤 409 ADMIN_USER_LOGIN_ID_DUPLICATE이다(500이 아니다)")
    void duplicateLoginIdRace() throws Exception {
        List<String> responses = sendWhileHeld(
                "insert into admin_user (login_id, password_hash, name, role, status) values ('park', '"
                        + PASSWORD_HASH + "', '박담당', 'SUPER', 'ACTIVE')",
                held -> {},
                createRequest(admin, "park", "박담당 둘"));

        assertThat(responses).singleElement().asString()
                .startsWith("409 ").contains("ADMIN_USER_LOGIN_ID_DUPLICATE");
        assertThat(jdbcTemplate.queryForList("select name from admin_user where login_id = 'park'", String.class))
                .containsExactly("박담당");
    }

    @Test
    @DisplayName("다른 트랜잭션이 대상 계정 행을 잡고 있으면 사용 중지는 3초 뒤 409 ADMIN_USER_BUSY로 끝나고 아무것도 바뀌지 않는다")
    void lockWaitLimit() throws Exception {
        MockHttpServletRequestBuilder request = statusRequest(admin, 9002, "DISABLED");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        long elapsed;
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            try {
                statement.execute("select id from admin_user where id = 9002 for update");
                long started = System.nanoTime();
                // 상한이 듣지 않으면 끝없이 기다리므로, 시험 쪽에서 8초까지만 기다린다.
                Future<?> result = pool.submit(() -> {
                    mockMvc.perform(request)
                            .andExpect(status().isConflict())
                            .andExpect(jsonPath("$.error.code").value("ADMIN_USER_BUSY"));
                    return null;
                });
                result.get(8, TimeUnit.SECONDS);
                elapsed = Duration.ofNanos(System.nanoTime() - started).toMillis();
            } finally {
                other.rollback();
                pool.shutdownNow();
            }
        }
        assertThat(elapsed).isBetween(2_900L, 5_000L);
        assertThat(row(9002)).containsEntry("status", "ACTIVE").containsEntry("session_version", 0);
    }

    /** CSRF 값을 붙여 이 세션으로 계정 추가를 보낸다. {@code null}인 칸은 본문에 넣지 않는다. */
    ResultActions create(MockHttpSession session, String loginId, String name) throws Exception {
        return mockMvc.perform(createRequest(session, loginId, name));
    }

    /** CSRF 값을 붙인 계정 추가 요청. */
    MockHttpServletRequestBuilder createRequest(MockHttpSession session, String loginId, String name)
            throws Exception {
        Map<String, String> body = new HashMap<>();
        if (loginId != null) {
            body.put("loginId", loginId);
        }
        if (name != null) {
            body.put("name", name);
        }
        return withCsrf(mockMvc, post("/api/admin/admin-users")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    /** CSRF 값을 붙여 이 세션으로 비밀번호 초기화를 보낸다. */
    ResultActions reset(MockHttpSession session, long id) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, post("/api/admin/admin-users/" + id + "/password-reset").session(session)));
    }

    /** CSRF 값을 붙여 이 세션으로 상태 바꾸기를 보낸다. {@code null}이면 본문에 상태를 넣지 않는다. */
    ResultActions changeStatus(MockHttpSession session, long id, String status) throws Exception {
        return mockMvc.perform(statusRequest(session, id, status));
    }

    /** CSRF 값을 붙인 상태 바꾸기 요청. */
    MockHttpServletRequestBuilder statusRequest(MockHttpSession session, long id, String status) throws Exception {
        Map<String, String> body = new HashMap<>();
        if (status != null) {
            body.put("status", status);
        }
        return withCsrf(mockMvc, patch("/api/admin/admin-users/" + id + "/status")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    /** 이 아이디·비밀번호로 로그인하고 그 세션을 돌려준다. */
    MockHttpSession loginWith(String loginId, String password) throws Exception {
        return (MockHttpSession) mockMvc.perform(loginRequest(mockMvc, loginId, password))
                .andExpect(status().isOk())
                .andReturn()
                .getRequest()
                .getSession(false);
    }

    /**
     * 다른 연결이 이 문장으로 행을 잡은 채 요청들을 한꺼번에 보내고, 요청이 모두 그 잠금을 기다리기 시작하면 할 일을 하고 커밋한다.
     * 요청마다 응답을 「상태 본문」으로 돌려준다.
     */
    List<String> sendWhileHeld(String holdSql, WhileHeld whileHeld, MockHttpServletRequestBuilder... requests)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests.length);
        CountDownLatch start = new CountDownLatch(1);
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            List<Future<String>> results = new ArrayList<>();
            try {
                statement.execute(holdSql);
                for (MockHttpServletRequestBuilder request : requests) {
                    results.add(pool.submit(() -> {
                        start.await();
                        var response = mockMvc.perform(request).andReturn().getResponse();
                        return response.getStatus() + " " + response.getContentAsString();
                    }));
                }
                start.countDown();
                waitUntilWaitingForLock(requests.length);
                whileHeld.run(statement);
                other.commit();
            } catch (Exception e) {
                other.rollback();
                throw e;
            }
            List<String> responses = new ArrayList<>();
            for (Future<String> result : results) {
                responses.add(result.get(10, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            pool.shutdownNow();
        }
    }

    /** 다른 연결 이만큼이 잠금을 기다리기 시작할 때까지 기다린다(2초까지). */
    void waitUntilWaitingForLock(int count) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbcTemplate.queryForObject(
                    "select count(*) from pg_stat_activity where wait_event_type = 'Lock' and datname = current_database()",
                    Integer.class);
            if (waiting != null && waiting >= count) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("요청 " + count + "개가 잠금을 기다리지 않았다");
    }

    /** 세션에 저장할 시험용 관리자 9001의 로그인 정보 — 이 판 번호로, 시험 시계의 처음 시각에 로그인한 것으로. */
    static SecurityContext storedLogin(int sessionVersion) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new LoginAdmin(9001L, "test-super", "시험 관리자", sessionVersion, FixedClockConfig.NOW)
                .toAuthentication());
        return context;
    }

    /** 시험 시계의 처음 시각에서 이만큼 옮긴 일시(DB에 넣는 값). */
    static OffsetDateTime at(Duration offset) {
        return OffsetDateTime.ofInstant(FixedClockConfig.NOW.plus(offset), ZoneOffset.UTC);
    }

    /** 이 번호의 계정 행. */
    Map<String, Object> row(long id) {
        return jdbcTemplate.queryForMap("select * from admin_user where id = ?", id);
    }

    /** 이 번호 계정의 임시 비밀번호 기간이 끝나는 시각. 비었으면 null. */
    Instant expiresAt(long id) {
        OffsetDateTime value = jdbcTemplate.queryForObject(
                "select temporary_password_expires_at from admin_user where id = ?", OffsetDateTime.class, id);
        return value == null ? null : value.toInstant();
    }

    /** 계정 추가·비밀번호 초기화가 성공했는지 보고 응답의 임시 비밀번호를 꺼낸다. */
    String temporaryPassword(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(body).at("/data/temporaryPassword").asString();
    }

    /** 이 아이디·비밀번호의 로그인이 401 LOGIN_FAILED와 정해진 문장으로 끝나는지 본다. */
    void loginFails(String loginId, String password) throws Exception {
        mockMvc.perform(loginRequest(mockMvc, loginId, password))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"))
                .andExpect(jsonPath("$.error.message").value(AdminLoginApiTest.FAILED_MESSAGE));
    }
}
