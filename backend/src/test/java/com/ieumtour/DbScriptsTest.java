package com.ieumtour;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * {@code docker compose up -d}로 DB를 처음 만들 때처럼 db/ 의 스크립트를 예시 데이터까지 모두 돌려 본다.
 * 스크립트 하나가 틀리면 각자 PC의 DB 컨테이너가 켜지지 않으므로, 병합 전에 여기서 잡는다.
 */
class DbScriptsTest {

    private static final String CONFIGURED_BANK_FIELDS = """
            select count(*) from site_setting
            where setting_key in ('bank_name', 'bank_account_no', 'bank_account_holder')
              and setting_value is not null
            """;

    @Test
    @DisplayName("db/ 스크립트가 예시까지 차례로 돌고 상품·관리자·약관·사이트 설정·예약 데이터가 준비된다")
    void allScriptsRun() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                assertThat(count(statement, "select count(*) from category")).isEqualTo(10);
                assertThat(count(statement, "select count(*) from travel_product")).isEqualTo(10);
                assertThat(count(statement, "select count(*) from travel_departure")).isPositive();
                assertThat(count(
                                statement,
                                """
                                select count(*) from travel_departure d
                                where not exists (select 1 from departure_price p
                                                  where p.departure_id = d.id and p.age_type = 'ADULT')
                                """))
                        .isZero();
                // 03: 예시 관리자가 들어가고, 상품 여섯 표의 created_by·updated_by 열두 칸이 저마다 admin_user를 가리킨다
                assertThat(count(
                                statement,
                                "select count(*) from admin_user where login_id = 'admin' and role = 'SUPER' and status = 'ACTIVE'"))
                        .isEqualTo(1);
                assertThat(count(
                                statement,
                                """
                                select count(distinct (c.conrelid, a.attname)) from pg_constraint c
                                join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
                                where c.contype = 'f' and c.confrelid = 'admin_user'::regclass
                                  and a.attname in ('created_by', 'updated_by')
                                  and c.conrelid in ('category'::regclass, 'travel_product'::regclass,
                                                     'product_image'::regclass, 'product_itinerary'::regclass,
                                                     'travel_departure'::regclass, 'departure_price'::regclass)
                                """))
                        .isEqualTo(12);
                assertThat(count(statement, "select count(distinct terms_type) from terms")).isEqualTo(7);
                // 15: 보이는 FAQ 셋·숨긴 FAQ 하나, 월이 있는 연혁 둘·없는 연혁 하나
                assertThat(count(statement, "select count(*) from faq where visible")).isEqualTo(3);
                assertThat(count(statement, "select count(*) from faq where not visible")).isEqualTo(1);
                assertThat(count(statement, "select count(*) from company_history where month is not null")).isEqualTo(2);
                assertThat(count(statement, "select count(*) from company_history where month is null")).isEqualTo(1);
                // 관리자 목록에서 상태와 한국 신청일로 두 예시를 따로 찾을 수 있다.
                assertThat(count(statement, """
                        select count(*) from reservation requested
                        join reservation confirmed on confirmed.status = 'CONFIRMED'
                        where requested.status = 'REQUESTED'
                          and requested.booker_email = 'request@example.invalid'
                          and confirmed.booker_email = 'confirm@example.invalid'
                          and (requested.requested_at at time zone 'Asia/Seoul')::date
                            > (confirmed.requested_at at time zone 'Asia/Seoul')::date
                        """)).isEqualTo(1);
                assertThat(count(statement, """
                        select count(*) from reservation r
                        where r.booker_name in ('예시접수', '예시확정')
                          and (select count(*) from reservation_traveler where reservation_id = r.id) = 1
                          and (select count(*) from terms_agreement where reservation_id = r.id) = 3
                          and exists (select 1 from reservation_status_history h
                                      where h.reservation_id = r.id and h.to_value = r.status)
                        """)).isEqualTo(2);
                assertThat(count(statement, CONFIGURED_BANK_FIELDS)).isEqualTo(3);
                assertThat(count(
                                statement,
                                """
                                insert into terms (terms_type, title, version, content_html, effective_at)
                                values ('SERVICE', '이용약관', '새 시험 판', '<p>시험용</p>', now())
                                returning id
                                """))
                        .isGreaterThan(7);
            }
        }
    }

    @Test
    @DisplayName("개발용 예시 없이 약관·설정 시험 데이터를 넣고 중복·잘못된 종류·관리자 참조를 검사한다")
    void contentFixturesAndConstraints() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), false)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                assertThat(count(statement, "select count(*) from reservation")).isZero();
                assertThat(count(statement, "select count(*) from terms")).isZero();
                assertThat(count(statement, "select count(*) from site_setting")).isZero();
                ScriptUtils.executeSqlScript(connection,
                        new EncodedResource(new ClassPathResource("content/fixtures.sql"), StandardCharsets.UTF_8));

                try (PreparedStatement currentTerms = connection.prepareStatement("""
                        select distinct on (terms_type) terms_type, version from terms
                        where effective_at <= ?
                        order by terms_type, effective_at desc, id desc
                        """)) {
                    currentTerms.setObject(1, FixedClockConfig.NOW.atOffset(ZoneOffset.UTC));
                    try (ResultSet resultSet = currentTerms.executeQuery()) {
                        int kinds = 0;
                        while (resultSet.next()) {
                            assertThat(resultSet.getString("version")).isEqualTo("시험 현재 판");
                            kinds++;
                        }
                        assertThat(kinds).isEqualTo(7);
                    }
                }
                assertThat(count(statement, """
                        select count(*) from site_setting
                        where setting_key = 'mail_order_business_no' and setting_value is null
                        """)).isEqualTo(1);
                assertThat(count(statement, CONFIGURED_BANK_FIELDS)).isEqualTo(3);
                assertThat(statement.executeUpdate("""
                        update site_setting set setting_value = null where setting_key = 'bank_account_no'
                        """)).isEqualTo(1);
                assertThat(count(statement, CONFIGURED_BANK_FIELDS)).isEqualTo(2);
                assertRejected(statement, "update terms set terms_type = 'UNKNOWN' where terms_type = 'MARKETING'", "23514");
                assertRejected(statement, """
                        insert into terms (terms_type, title, version, content_html, effective_at)
                        select terms_type, title, version, content_html, effective_at from terms
                        where terms_type = 'SERVICE' and version = '시험 현재 판'
                        """, "23505");
                assertRejected(statement, "insert into site_setting (setting_key) values ('company_name')", "23505");
                assertRejected(statement, "update site_setting set updated_by = -1", "23503");
                // 15: FAQ·연혁은 필수 칸이 비면 거절하고, 연혁의 월은 비우거나 1–12만 받는다
                assertThat(count(statement, "select count(*) from faq")).isZero();
                assertRejected(statement, "insert into faq (category, question, answer_html, display_order) values ('분류', '질문', '<p>답</p>', 1)", "23502");
                assertRejected(statement, "insert into company_history (year, display_order) values (2026, 1)", "23502");
                assertRejected(statement, "insert into company_history (year, month, content, display_order) values (2026, 0, '내용', 1)", "23514");
                assertRejected(statement, "insert into company_history (year, month, content, display_order) values (2026, 13, '내용', 1)", "23514");
                assertThat(statement.executeUpdate(
                        "insert into company_history (year, month, content, display_order) values (2026, null, '내용', 1), (2026, 12, '내용', 2)"))
                        .isEqualTo(2);
            }
        }
    }

    @Test
    @DisplayName("입금 요청 키는 정정 후에도 예약 안에서 유일하다")
    void paymentRequestKeyRemainsUniqueAfterVoid() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                long firstReservation = count(statement,
                        "select id from reservation where booker_email = 'request@example.invalid'");
                long otherReservation = count(statement,
                        "select id from reservation where booker_email = 'confirm@example.invalid'");
                String key = "268f9228-9349-4cbb-89ae-44fe9ab2422f";
                String otherKey = "ffda1343-ff85-4dbf-a00a-bb3a9d71af0e";
                String firstPayment = insertPayment(firstReservation, key);

                long paymentId = count(statement, firstPayment + " returning id");
                assertRejected(statement, firstPayment, "23505");

                assertThat(statement.executeUpdate("""
                        update payment
                        set voided_at = now(),
                            voided_by = (select id from admin_user where login_id = 'admin'),
                            void_reason = '시험 정정'
                        where id = %d
                        """.formatted(paymentId))).isEqualTo(1);
                assertRejected(statement, firstPayment, "23505");

                assertThat(statement.executeUpdate(insertPayment(otherReservation, key))).isEqualTo(1);
                assertThat(statement.executeUpdate(insertPayment(firstReservation, otherKey))).isEqualTo(1);
            }
        }
    }

    private static String insertPayment(long reservationId, String requestId) {
        return """
                insert into payment (reservation_id, payment_type, method, amount, paid_at, request_id)
                values (%d, 'DEPOSIT', 'BANK_TRANSFER', 30000, now(), '%s')
                """.formatted(reservationId, requestId);
    }

    private static void assertRejected(Statement statement, String sql, String sqlState) {
        assertThatThrownBy(() -> statement.executeUpdate(sql))
                .isInstanceOfSatisfying(SQLException.class, ex -> assertThat(ex.getSQLState()).isEqualTo(sqlState));
    }

    /** 숫자 하나를 돌려주는 SQL을 실행한다. */
    private static long count(Statement statement, String sql) throws SQLException {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getLong(1);
        }
    }
}
