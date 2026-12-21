package com.ieumtour.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ieumtour.support.TestcontainersConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class MemberLocalSchemaTest {

    private static final Path SCRIPTS = Path.of("..", "db");
    private static final String INSERT = """
            insert into member (name, phone, email, password_hash) values ('시험회원', '01000000000', ?, ?)
            """;
    private static final String HASH = new BCryptPasswordEncoder(4).encode(UUID.randomUUID().toString());

    @Container
    private final PostgreSQLContainer db = new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE));
    private Connection connection;
    private Statement sql;

    // 개발용 예시 없이 28번 직전까지의 새 DB를 만든다.
    @BeforeEach
    void beforeMigration() throws Exception {
        connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
        sql = connection.createStatement();
        try (var files = Files.list(SCRIPTS)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".sql") && name.compareTo("28_") < 0 && !name.endsWith("_sample.sql")) {
                    sql.execute(Files.readString(file));
                }
            }
        }
    }

    // 연결과 함께 이 시험의 명령문도 닫는다.
    @AfterEach
    void closeConnection() throws SQLException {
        if (connection != null) {
            connection.close();
        }
    }

    // 회원 표에 자체 가입용 칸과 제약을 추가한다.
    private void migrate() throws Exception {
        sql.execute(Files.readString(SCRIPTS.resolve("28_member_local_account.sql")));
    }

    @Test
    @DisplayName("이메일이 없는 회원은 여럿 가입하고 같은 이메일로는 한 명만 가입한다")
    void allowsNullEmailsAndHandlesDuplicateByConstraintName() throws Exception {
        migrate();
        assertThat(insert(null, null)).isOne();
        assertThat(insert(null, null)).isOne();
        String email = "first.last+local@example.invalid";
        assertThat(insert(email, HASH)).isOne();
        String otherHash = new BCryptPasswordEncoder(4).encode(UUID.randomUUID().toString());
        assertRejected("23505", () -> insert(email, otherHash));
        try (PreparedStatement duplicate = connection.prepareStatement(
                INSERT + "on conflict on constraint member_email_unique do nothing")) {
            duplicate.setString(1, email);
            duplicate.setString(2, otherHash);
            assertThat(duplicate.executeUpdate()).isZero();
        }
        assertThat(count("select count(*) from member where email is not null")).isOne();
    }

    @Test
    @DisplayName("정리하지 않은 이메일과 이메일·해시 중 하나만 있는 계정, 해시 형식이 아닌 값은 거절한다")
    void rejectsInvalidCredentials() throws Exception {
        migrate();
        for (String invalid : List.of("A@example.invalid", "a@Example.invalid", " a@example.invalid",
                "a@example.invalid ", "a@example.invalid\n", "한@example.invalid", "\u212A@example.invalid",
                "", "no-at", "@example.invalid", "a@")) {
            assertRejected("23514", () -> insert(invalid, HASH));
        }
        String email = "test@example.invalid";
        assertRejected("23514", () -> insert(email, null));
        assertRejected("23514", () -> insert(null, HASH));
        assertRejected("23514", () -> insert(email, "해시가 아닌 시험용 원문"));
        assertRejected("23514", () -> insert(email, HASH.substring(0, 59)));
        assertRejected("23514", () -> insert(email, HASH + "a"));
        assertRejected("23514", () -> insert(email, HASH.replace("$04$", "$03$")));
        assertRejected("23514", () -> insert(email, HASH.replace("$04$", "$32$")));
    }

    @Test
    @DisplayName("로그인 실패 횟수와 세션 판 번호는 음수로 바꾸거나 비울 수 없다")
    void rejectsNegativeAndNullCounters() throws Exception {
        migrate();
        assertThat(insert("local@example.invalid", HASH)).isOne();
        assertThat(sql.executeUpdate("update member set failed_login_count = failed_login_count + 1")).isOne();
        assertThat(count("select count(*) from member where failed_login_count = 1")).isOne();
        assertThat(sql.executeUpdate("""
                update member set failed_login_count = 0, locked_until = now() + interval '10 minutes',
                    session_version = session_version + 1
                """)).isOne();
        assertThat(count("""
                select count(*) from member where failed_login_count = 0 and locked_until > now() and session_version = 1
                """)).isOne();
        for (String column : List.of("failed_login_count", "session_version")) {
            assertRejected("23514", () -> sql.executeUpdate("update member set " + column + " = -1"));
            assertRejected("23502", () -> sql.executeUpdate("update member set " + column + " = null"));
        }
    }

    @Test
    @DisplayName("기존 회원에 이메일만 들어 있으면 28번이 실패하고 새 칸은 남지 않는다")
    void rollsBackIfEmailWasFilledManually() throws Exception {
        assertThat(sql.executeUpdate("""
                insert into member (name, phone, email) values ('직접 입력', '01000000000', 'before@example.invalid')
                """)).isOne();
        assertRejected("23514", this::migrate);
        sql.execute("rollback");
        assertThat(count("""
                select count(*) from information_schema.columns
                where table_schema = 'public' and table_name = 'member'
                    and column_name in ('password_hash', 'failed_login_count', 'locked_until', 'session_version')
                """)).isZero();
        assertThat(count("select count(*) from member where email is not null")).isOne();
    }

    // 두 값의 조합을 바꿔 가며 회원 한 명을 저장한다.
    private int insert(String email, String hash) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, email);
            statement.setString(2, hash);
            return statement.executeUpdate();
        }
    }

    // SQL 오류 종류로 어떤 제약에 걸렸는지 확인한다.
    private static void assertRejected(String state, Executable action) {
        assertThat(assertThrows(SQLException.class, action).getSQLState()).isEqualTo(state);
    }

    // 조회 결과에서 건수를 읽는다.
    private long count(String query) throws SQLException {
        try (ResultSet rows = sql.executeQuery(query)) {
            assertThat(rows.next()).isTrue();
            return rows.getLong(1);
        }
    }
}
