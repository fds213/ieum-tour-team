package com.ieumtour;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
    @DisplayName("db/ 스크립트가 예시까지 차례로 돌고 상품·관리자·약관·사이트 설정 데이터가 준비된다")
    void allScriptsRun() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                assertThat(count(statement, "select count(*) from category")).isEqualTo(11);
                // 14: 국내여행 아래가 화성·제주·서울·강원도·남부·체험이고, 요트 체험은 날짜마다 출발건 하나다
                assertThat(count(statement, "select count(*) from category where parent_id = 1 and name in ('강원도', '남부', '체험')"))
                        .isEqualTo(3);
                assertThat(count(statement, "select count(*) from travel_departure where product_id = 2 and id % 10 <> 0"))
                        .isZero();
                assertThat(count(statement, """
                                select count(*) from travel_departure
                                where product_id = 2 and start_time = time '10:00'
                                  and extract(dow from departure_date)::integer in (0, 5, 6)
                                """))
                        .isEqualTo(count(statement, """
                                select count(*) from generate_series((now() at time zone 'Asia/Seoul')::date,
                                                                     (now() at time zone 'Asia/Seoul')::date + 120,
                                                                     interval '1 day') day
                                where extract(dow from day)::integer in (0, 5, 6)
                                """))
                        .isPositive();
                assertThat(count(statement, """
                                select count(*) from travel_product p
                                join product_itinerary i on i.product_id = p.id
                                where p.id = 2 and (p.highlights_html || p.detail_html || i.content_html) like '%회차%'
                                """))
                        .isZero();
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
    @DisplayName("이미 쓰던 DB에 14번을 다시 돌려도 직접 넣은 출발건은 남고, 예약 있는 오후 예시 회차는 마감되며, 체험에 하위 카테고리가 있으면 멈춘다")
    void experienceSampleKeepsExistingData() throws Exception {
        String script = Files.readString(Path.of("..", "db", "14_product_experience_values_sample.sql"), StandardCharsets.UTF_8);
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                // 준비: 관리자가 직접 넣은 오후 출발건(번호 끝 1), 02 규칙대로 만든 2030-01-04(금) 오후 예시 회차 둘 — 14:00에만 예약
                statement.execute("""
                        insert into travel_departure (id, product_id, departure_date, return_date, start_time, min_pax, max_pax, status)
                        values (20000001, 2, date '2030-01-05', date '2030-01-05', time '14:00', 2, 12, 'OPEN'),
                               (23001041, 2, date '2030-01-04', date '2030-01-04', time '14:00', 2, 12, 'OPEN'),
                               (23001042, 2, date '2030-01-04', date '2030-01-04', time '16:30', 2, 12, 'OPEN');
                        insert into departure_price (departure_id, age_type, price)
                        values (20000001, 'ADULT', 70000), (23001041, 'ADULT', 65000), (23001042, 'ADULT', 65000);
                        insert into reservation (reservation_no, product_id, departure_id, channel, payment_plan, booker_name,
                                                 booker_phone, booker_email, pax_adult, pax_child, pax_infant,
                                                 total_amount, deposit_amount, deposit_due_at)
                        values ('IE-TEST-000001', 2, 23001041, 'WEB', 'FULL', '시험', '01000000000', 'test@example.com',
                                1, 0, 0, 65000, 65000, now() + interval '1 day');
                        """);

                statement.execute(script);

                assertThat(count(statement, "select count(*) from departure_price where departure_id = 20000001")).isEqualTo(1);
                assertThat(count(statement, "select count(*) from travel_departure where id = 20000001 and status = 'OPEN'"))
                        .isEqualTo(1);
                assertThat(count(statement, "select count(*) from travel_departure where id = 23001041 and status = 'CLOSED'"))
                        .isEqualTo(1);
                assertThat(count(statement, "select count(*) from departure_price where departure_id = 23001041")).isEqualTo(1);
                assertThat(count(statement, "select count(*) from travel_departure where id = 23001042")).isZero();

                // 체험(3)이 아직 최상위이고 그 아래에 하위 카테고리가 있으면 아무것도 바꾸지 않고 멈춘다
                statement.execute("""
                        update category set parent_id = null, display_order = 3 where id = 3;
                        update category set name = '강원' where id = 14;
                        insert into category (parent_id, name, display_order) values (3, '바다 체험', 1);
                        """);
                assertThatThrownBy(() -> statement.execute(script)).hasMessageContaining("하위 카테고리");
                statement.execute("rollback");
                assertThat(count(statement, "select count(*) from category where id = 3 and parent_id is null")).isEqualTo(1);
                assertThat(count(statement, "select count(*) from category where id = 14 and name = '강원'")).isEqualTo(1);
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
            }
        }
    }

    private static void assertRejected(Statement statement, String sql, String sqlState) {
        assertThatThrownBy(() -> statement.executeUpdate(sql))
                .isInstanceOfSatisfying(SQLException.class, ex -> assertThat(ex.getSQLState()).isEqualTo(sqlState));
    }

    /** 숫자 하나를 돌려주는 SQL을 실행한다. */
    private static long count(Statement statement, String sql) throws SQLException {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }
}
