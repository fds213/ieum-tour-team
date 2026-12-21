package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ieumtour.support.TestcontainersConfig;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.*;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.jdbc.Sql;

@SpringBootTest
@TestPropertySource(properties = {"spring.profiles.active=test", "TEST_PASSWORD_RESET_ENABLED=false"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import(TestcontainersConfig.class)
class MemberPasswordResetClosedTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    @Test
    @Sql(statements = "delete from member where email='off@example.org'", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    @DisplayName("두 조건이 다 갖춰지지 않으면 등록 번호·CSRF가 맞아도 본문 검사 전에 403이고 회원이 그대로다")
    void closed() throws Exception {
        db.update("insert into member (name, phone, email, password_hash) values ('회원','01012345678','off@example.org',?)",
                PASSWORD_HASH);
        var before = db.queryForMap("select * from member where email='off@example.org'");
        String valid = """
                {"email":"off@example.org","phone":"01012345678","newPassword":"change this test password"}
                """.strip();
        for (String body : List.of(valid, valid.replace("{", "{\"TEST_PASSWORD_RESET_ENABLED\":true,"
                + "\"VITE_TEST_PASSWORD_RESET_ENABLED\":true,\"VITE_TEST_PASSWORD_RESET\":true,\"profile\":\"fake-accounts\","), "{")) {
            mvc.perform(withCsrf(mvc, post("/api/auth/password-reset").contentType("application/json").content(body)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        }
        assertThat(db.queryForMap("select * from member where email='off@example.org'")).isEqualTo(before);
    }
}

@TestPropertySource(properties = "spring.profiles.active=fake-accounts")
class MemberPasswordResetProfileOnlyTest extends MemberPasswordResetClosedTest {}

@TestPropertySource(properties = "TEST_PASSWORD_RESET_ENABLED=true")
class MemberPasswordResetFlagOnlyTest extends MemberPasswordResetClosedTest {}
