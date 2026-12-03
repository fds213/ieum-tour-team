package com.ieumtour;

import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.support.TestcontainersConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * {@code docker compose up -d}로 DB를 처음 만들 때처럼 db/ 의 스크립트를 예시 데이터까지 모두 돌려 본다.
 * 스크립트 하나가 틀리면 각자 PC의 DB 컨테이너가 켜지지 않으므로, 병합 전에 여기서 잡는다.
 */
class DbScriptsTest {

    @Test
    @DisplayName("db/ 의 스크립트가 예시 데이터까지 차례로 돌고, 예시 출발건마다 성인 가격이 있고, 상품 표 작성자 칸이 관리자 계정을 가리킨다")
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
            }
        }
    }

    /** 숫자 하나를 돌려주는 SQL을 실행한다. */
    private static long count(Statement statement, String sql) throws SQLException {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }
}
