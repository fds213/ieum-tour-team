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
    @DisplayName("db/ 스크립트가 예시까지 차례로 돌고 상품·관리자·약관·사이트 설정·예약 데이터가 준비된다")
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
                assertThat(count(statement, """
                        select count(*) from (
                            select product_id from product_image group by product_id
                            having count(*) = 3 and count(*) filter (where image_type = 'THUMBNAIL') = 1
                               and bool_and(file_url like 'http://localhost:8080/dev-images/%.webp')
                        ) photos
                        """)).isEqualTo(10);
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
                assertThat(count(statement, "select count(distinct terms_type) from terms")).isEqualTo(8);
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
                          and r.cash_receipt_requested is null
                          and r.occupied_seats is null
                          and (select count(*) from reservation_traveler where reservation_id = r.id) = 1
                          and (select count(*) from terms_agreement where reservation_id = r.id) = 3
                          and exists (select 1 from reservation_status_history h
                                      where h.reservation_id = r.id and h.to_value = r.status)
                        """)).isEqualTo(2);
                assertThat(statement.executeUpdate("""
                        update reservation set occupied_seats = 0 where booker_name = '예시접수'
                        """)).isEqualTo(1);
                assertThat(statement.executeUpdate("""
                        update reservation set occupied_seats = 1 where booker_name = '예시확정'
                        """)).isEqualTo(1);
                assertRejected(statement, """
                        update reservation set occupied_seats = -1 where booker_name = '예시확정'
                        """, "23514");
                assertThat(count(statement, CONFIGURED_BANK_FIELDS)).isEqualTo(3);
                assertThat(count(
                                statement,
                                """
                                insert into terms (terms_type, title, version, content_html, effective_at)
                                values ('SERVICE', '이용약관', '새 시험 판', '<p>시험용</p>', now())
                                returning id
                                """))
                        .isGreaterThan(8);
            }
        }
    }

    @Test
    @DisplayName("23번을 두 번 실행해도 예약 50건과 입금 12건이 남고 취소를 제외한 114명만 정원 안에서 자리를 쓴다")
    void moreReservationSamples() throws Exception {
        Path dbDir = Path.of("..", "db");
        String script = Files.readString(dbDir.resolve("23_reservation_more_values_sample.sql"));
        try (PostgreSQLContainer db = new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE))) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement();
                    var scripts = Files.list(dbDir)) {
                // 02번이 미리 채운 좌석과 14번의 기존 예약을 23번 실행 직전에 기록한다.
                for (Path file : scripts.sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".sql") && name.compareTo("23_") < 0) {
                        statement.execute(Files.readString(file));
                    }
                }
                statement.execute("""
                        create temporary table original as table reservation;
                        create temporary table seats as select id, reserved_pax from travel_departure;
                        create temporary view added as
                            select * from reservation where booker_phone between '01000002001' and '01000002050';
                        """);

                // 기존 예약은 보존한다. 관리자가 수정한 회차 외에는 한 석씩만 남아 요트에 세 명이 탈 수 없다.
                connection.setAutoCommit(false);
                statement.execute("""
                        update reservation set booker_phone = '01000002001' where booker_name = '예시접수';
                        update travel_departure set reserved_pax = max_pax - 1 where product_id = 2;
                        update travel_departure set reserved_pax = 0, status = 'OPEN',
                            updated_by = (select id from admin_user where login_id = 'admin')
                        where id = (select max(id) from travel_departure where product_id = 2);
                        """);
                statement.execute(script);
                assertThat(count(statement, "select count(*) from added where booker_phone = '01000002001'")).isOne();
                assertThat(count(statement, "select count(*) from added where booker_name = '예시접수'")).isOne();
                assertThat(count(statement, "select count(*) from added where booker_phone = '01000002002'")).isZero();
                connection.rollback();
                connection.setAutoCommit(true);

                for (int run = 1; run <= 2; run++) {
                    statement.execute(script);
                    assertThat(count(statement, "select count(*) from added")).as("%d회 실행 후 예약", run).isEqualTo(50);
                    assertThat(count(statement, """
                            select count(distinct booker_phone) from added where booker_phone ~ '^01000002[0-9]{3}$'
                            """)).isEqualTo(50);
                    assertThat(count(statement, "select count(*) from (table original except table reservation) missing")).isZero();
                    assertThat(count(statement, """
                            select count(*) from travel_departure d join seats s using (id)
                            left join (select departure_id, sum(pax_adult + pax_child) as occupied
                                       from added where status <> 'CANCELLED' group by departure_id) a
                                on a.departure_id = d.id
                            where d.reserved_pax > d.max_pax or d.reserved_pax <> s.reserved_pax + coalesce(a.occupied, 0)
                            """)).as("정원 초과 또는 예약 인원이 맞지 않는 출발건").isZero();
                    assertThat(count(statement, """
                            select sum(d.reserved_pax - s.reserved_pax) from travel_departure d join seats s using (id)
                            """)).isEqualTo(114);
                    assertThat(count(statement, """
                            select count(*) from (
                                select status, payment_status, count(*) from added group by status, payment_status
                                except values ('REQUESTED','UNPAID',20), ('CONFIRMED','UNPAID',15),
                                    ('CONFIRMED','DEPOSIT_PAID',8), ('CONFIRMED','PAID',4), ('CANCELLED','UNPAID',3)
                            ) mismatch
                            """)).as("상태별 예약 건수 차이").isZero();
                    assertThat(count(statement, """
                            select count(*) from added r join travel_product p on p.id = r.product_id
                            where (select count(*) = r.pax_adult + r.pax_child and sum(t.price) = r.total_amount
                                   and r.deposit_amount = case p.deposit_type
                                       when 'RATE' then sum(t.price) * p.deposit_rate / 100
                                       else sum(least(t.price, p.deposit_amount)) end
                                   from reservation_traveler t where t.reservation_id = r.id)
                              and (select count(distinct t.terms_type) from terms_agreement a join terms t on t.id = a.terms_id
                                   where a.reservation_id = r.id and t.terms_type in
                                       ('SERVICE', 'PRIVACY_CONSENT', p.region_type || '_TRAVEL')) = 3
                              and (select count(*) from reservation_status_history h where h.reservation_id = r.id)
                                  = 1 + (r.status <> 'REQUESTED')::int + (r.payment_status <> 'UNPAID')::int
                            """)).as("여행자·금액·약관·이력이 맞는 예약").isEqualTo(50);
                    assertThat(count(statement, """
                            select count(*) from payment p join added r on r.id = p.reservation_id
                            """)).isEqualTo(12);
                    assertThat(count(statement, """
                            select count(distinct r.id) from added r join payment p on r.id = p.reservation_id
                            where p.payment_type = r.payment_plan and p.request_id is not null
                              and r.requested_at <= r.confirmed_at and r.confirmed_at <= p.paid_at
                              and ((r.payment_status = 'DEPOSIT_PAID' and p.payment_type = 'DEPOSIT' and p.amount = r.deposit_amount)
                                or (r.payment_status = 'PAID' and p.payment_type = 'FULL' and p.amount = r.total_amount))
                            """)).isEqualTo(12);
                }
            }
        }
    }

    @Test
    @DisplayName("21번을 반복해도 기존 대표와 상세 사진 순서를 유지하고 상세 0·28·29·30장에 2·2·1·0장만 붙인다")
    void samplePhotosRespectGalleryLimit() throws Exception {
        String script = Files.readString(Path.of("..", "db", "21_product_photos_values_sample.sql"));
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                statement.execute("""
                        delete from product_image where product_id <= 4;
                        insert into product_image (product_id, image_type, file_url, display_order)
                        select id, 'THUMBNAIL', '/files/cover-' || id, 1 from travel_product where id <= 4;
                        insert into product_image (product_id, image_type, file_url, display_order)
                        select id, 'GALLERY', '/files/' || id || '-' || n, n * 2
                        from (values (2, 28), (3, 29), (4, 30)) as uploads(id, amount),
                             generate_series(1, amount) n;
                        create temporary table original as select * from product_image where product_id <= 4;
                        """);
                for (int run = 1; run <= 2; run++) {
                    statement.execute(script);
                    assertThat(count(statement, """
                            select count(*) from (table original except table product_image) missing
                            """)).isZero();
                    assertThat(count(statement, "select count(*) from product_image where product_id <= 4 and image_type = 'THUMBNAIL'"))
                            .isEqualTo(4);
                    try (ResultSet counts = statement.executeQuery("""
                            select product_id, count(*) from product_image where product_id <= 4 and image_type = 'GALLERY'
                            group by product_id order by product_id
                            """)) {
                        for (long expected : new long[] {2, 30, 30, 30}) {
                            assertThat(counts.next()).isTrue();
                            assertThat(counts.getLong(2)).as("상품 %d 상세 사진", counts.getLong(1)).isEqualTo(expected);
                        }
                    }
                    assertThat(count(statement, """
                            select count(*) from product_image i
                            join (values (1, 1, 2), (1, 2, 3), (2, 1, 57), (2, 2, 58), (3, 1, 59)) expected(id, n, pos)
                              on i.product_id = expected.id and i.display_order = expected.pos
                             and i.file_url = 'http://localhost:8080/dev-images/' || expected.id || '-' || n || '.webp'
                            where i.image_type = 'GALLERY'
                            """)).isEqualTo(5);
                }
            }
        }
    }

    @Test
    @DisplayName("예시 없는 DB의 1번 상품은 21번을 반복해도 사진이 그대로이고 예시 상품은 코드로 찾는다")
    void samplePhotosMatchProductCode() throws Exception {
        String script = Files.readString(Path.of("..", "db", "21_product_photos_values_sample.sql"));
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), false)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                statement.execute("""
                        insert into category (id, name) values (1, '국내');
                        insert into travel_product (id, product_code, category_id, name, product_type, region_type,
                            nights, days, default_min_pax, default_max_pax, deposit_type, deposit_amount, balance_due_days, status)
                        values (1, 'LOCAL-CUSTOM-001', 1, '직접 등록', 'FREE', 'DOMESTIC', 0, 1, 1, 10, 'FIXED', 0, 0, 'DRAFT');
                        insert into product_image (product_id, image_type, file_url, display_order)
                        values (1, 'THUMBNAIL', '/files/cover', 1), (1, 'GALLERY', '/dev-images/local.svg', 4);
                        create temporary table original as table product_image;
                        """);
                for (int run = 1; run <= 2; run++) {
                    statement.execute(script);
                    assertThat(count(statement, "select count(*) from product_image")).isEqualTo(2);
                    assertThat(count(statement, "select count(*) from (table original except table product_image) missing"))
                            .isZero();
                }
                statement.execute("update travel_product set product_code = 'JP-002' where id = 1");
                statement.execute(script);
                assertThat(count(statement, """
                        select count(*) from product_image where product_id = 1 and file_url in
                        ('/files/cover', 'http://localhost:8080/dev-images/10-1.webp', 'http://localhost:8080/dev-images/10-2.webp')
                        """)).isEqualTo(3);
                assertThat(count(statement, "select count(*) from product_image")).isEqualTo(3);
            }
        }
    }

    @Test
    @DisplayName("이미 쓰던 DB에 16번을 다시 돌려도 직접 넣은 출발건은 남고, 예약 있는 오후 예시 회차는 마감되며, 체험에 하위 카테고리가 있으면 멈춘다")
    void experienceSampleKeepsExistingData() throws Exception {
        String script = Files.readString(Path.of("..", "db", "16_product_experience_values_sample.sql"), StandardCharsets.UTF_8);
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                // 준비: 관리자가 직접 넣은 오후 출발건(번호 끝 1), 02 규칙대로 만든 2030-01-04(금) 오후 예시 회차 둘 — 14:00에만 예약
                statement.execute("""
                        insert into travel_departure (id, product_id, departure_date, return_date, start_time, min_pax, max_pax, status)
                        values (20000001, 2, date '2030-01-05', date '2030-01-05', time '14:00', 2, 12, 'OPEN');
                        insert into departure_price (departure_id, age_type, price)
                        values (20000001, 'ADULT', 70000);
                        """ + sampleAfternoon("23001041", "14:00") + sampleAfternoon("23001042", "16:30") + """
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
                assertThat(count(statement, "select count(*) from departure_price where departure_id = 23001041")).isEqualTo(2);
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
    @DisplayName("26번을 적용해도 예약 동의와 약관 원문이 유지되고 가입 필수 두 판에 회원 번호로 동의할 수 있다")
    void signupTermsKeepReservationAgreements() throws Exception {
        Path dbDir = Path.of("..", "db");
        try (PostgreSQLContainer db = new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE))) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement();
                    var scripts = Files.list(dbDir)) {
                for (Path file : scripts.sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".sql") && name.compareTo("26_") < 0) {
                        statement.execute(Files.readString(file));
                    }
                }
                statement.execute("""
                        create temporary table old_terms as table terms;
                        create temporary table old_agreements as table terms_agreement;
                        """);
                assertThat(count(statement, """
                        select count(*) from old_agreements a join old_terms t on t.id = a.terms_id
                        where a.reservation_id is not null and a.member_id is null and t.terms_type = 'PRIVACY_CONSENT'
                        """)).isPositive();

                statement.execute(Files.readString(dbDir.resolve("26_signup_terms_type.sql")));
                assertThat(count(statement, "select count(*) from terms where terms_type = 'SIGNUP_PRIVACY_CONSENT'"))
                        .isZero();
                String sample = Files.readString(dbDir.resolve("26_signup_terms_values_sample.sql"));
                statement.execute(sample);
                statement.execute(sample);
                assertThat(count(statement, "select count(*) from (table old_terms except table terms) missing")).isZero();
                assertThat(count(statement, "select count(*) from (table old_agreements except table terms_agreement) missing"))
                        .isZero();
                assertThat(count(statement, "select count(*) from terms_agreement"))
                        .isEqualTo(count(statement, "select count(*) from old_agreements"));

                long member = count(statement, "insert into member (name, phone) values ('예시회원', '01000000000') returning id");
                assertThat(statement.executeUpdate("""
                        insert into terms_agreement (member_id, terms_id, agreed_at)
                        select %d, id, now() from terms
                        where terms_type in ('SERVICE', 'SIGNUP_PRIVACY_CONSENT') and effective_at <= now()
                        """.formatted(member))).isEqualTo(2);
                assertThat(count(statement, """
                        select count(distinct t.terms_type) from terms_agreement a join terms t on t.id = a.terms_id
                        where a.member_id = %d and a.reservation_id is null
                          and t.terms_type in ('SERVICE', 'SIGNUP_PRIVACY_CONSENT')
                        """.formatted(member))).isEqualTo(2);
            }
        }
    }

    @Test
    @DisplayName("28번을 적용해도 휴대폰이 같은 두 명을 포함한 소셜 회원 셋과 연결·동의·예약이 그대로 남는다")
    void keepsSocialMembersAndRecords() throws Exception {
        Path dbDir = Path.of("..", "db");
        try (PostgreSQLContainer db = new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE))) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement();
                    var scripts = Files.list(dbDir)) {
                for (Path file : scripts.sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".sql") && name.compareTo("28_") < 0) {
                        statement.execute(Files.readString(file));
                    }
                }
                statement.execute("""
                        insert into member (id, name, phone, status, last_login_at) values
                            (101, '첫째', '01000000001', 'ACTIVE', now()),
                            (102, '둘째', '01000000001', 'ACTIVE', null),
                            (103, '셋째', '01000000002', 'DISABLED', now());
                        insert into member_social_account (member_id, provider, provider_user_id) values
                            (101, 'GOOGLE', 'one'), (102, 'KAKAO', 'two'), (103, 'NAVER', 'three');
                        """);
                assertThat(statement.executeUpdate("""
                        insert into terms_agreement (member_id, terms_id, agreed_at)
                        select m.id, t.id, now() from member m cross join terms t
                        where t.terms_type in ('SERVICE', 'SIGNUP_PRIVACY_CONSENT') and t.effective_at <= now()
                        """)).isEqualTo(6);
                assertThat(statement.executeUpdate("""
                        update reservation set member_id = 101 where id = (select min(id) from reservation)
                        """)).isOne();
                statement.execute("""
                        create temporary table old_members as table member;
                        create temporary table old_accounts as table member_social_account;
                        create temporary table old_agreements as table terms_agreement;
                        create temporary table old_reservations as table reservation;
                        """);

                statement.execute(Files.readString(dbDir.resolve("28_member_local_account.sql")));

                assertUnchanged(statement, "old_members", """
                        select id, name, phone, email, status, last_login_at, created_at, updated_at from member
                        """);
                assertUnchanged(statement, "old_accounts", "table member_social_account");
                assertUnchanged(statement, "old_agreements", "table terms_agreement");
                assertUnchanged(statement, "old_reservations", "table reservation");
                assertThat(count(statement, """
                        select count(*) from member where password_hash is null and failed_login_count = 0
                            and locked_until is null and session_version = 0
                        """)).isEqualTo(3);
            }
        }
    }

    // 앞뒤의 행 수가 같고 원래 행이 모두 남아 있는지 기존 칸 전체로 비교한다.
    private static void assertUnchanged(Statement statement, String before, String after) throws SQLException {
        long original = count(statement, "select count(*) from " + before);
        assertThat(original).as(before).isPositive();
        assertThat(count(statement, "select count(*) from (" + after + ") current_rows")).as(before).isEqualTo(original);
        assertThat(count(statement, "select count(*) from (table " + before + " except all " + after + ") missing"))
                .as(before).isZero();
    }

    @Test
    @DisplayName("회원은 제공자와 사용자 번호로 구분하고 가입 동의와 예약 동의는 각각 한 번만 남긴다")
    void memberAndAgreementConstraints() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                // 기존 예약과 그 예약에서 동의한 약관 판을 그대로 쓸 수 있다.
                long reservation = count(statement, """
                        select id from reservation where booker_email = 'request@example.invalid' and member_id is null
                        """);
                long terms = count(statement, """
                        select a.terms_id from terms_agreement a join terms t on t.id = a.terms_id
                        where a.reservation_id = %d and a.member_id is null and t.terms_type = 'SERVICE'
                        """.formatted(reservation));

                String signup = "insert into member (name, phone) values ('예시회원', '01000000000') returning id";
                long first = count(statement, signup);
                long second = count(statement, signup);
                String link = """
                        insert into member_social_account (member_id, provider, provider_user_id)
                        values (%d, '%s', '123')
                        """;
                statement.executeUpdate(link.formatted(first, "GOOGLE"));
                statement.executeUpdate(link.formatted(second, "KAKAO"));
                statement.executeUpdate(link.formatted(first, "NAVER"));
                assertRejected(statement, link.formatted(second, "GOOGLE"), "23505");
                assertRejected(statement, link.formatted(first, "OTHER"), "23514");
                assertRejected(statement, "insert into member (name, phone) values ('예시회원', '01100000000')", "23514");

                assertRejected(statement, """
                        insert into member_social_account (member_id, provider, provider_user_id)
                        values (%d, 'GOOGLE', '  ')
                        """.formatted(first), "23514");
                assertRejected(statement, "update reservation set member_id = -1 where id = " + reservation, "23503");
                assertThat(statement.executeUpdate(
                        "update reservation set member_id = " + first + " where id = " + reservation)).isOne();

                String agree = """
                        insert into terms_agreement (reservation_id, member_id, terms_id, agreed_at)
                        values (%s, %s, %d, now())
                        """;
                statement.executeUpdate(agree.formatted(null, first, terms));
                statement.executeUpdate(agree.formatted(null, second, terms));
                assertRejected(statement, agree.formatted(null, first, terms), "23505");
                assertRejected(statement, agree.formatted(reservation, null, terms), "23505");
                assertRejected(statement, agree.formatted(null, null, terms), "23514");
                assertRejected(statement, agree.formatted(reservation, first, terms), "23514");
            }
        }
    }

    @Test
    @DisplayName("상품 옵션은 상품마다 1인실 한 행이고, 0원·숨김은 되지만 빈 이름·음수 가격·다른 유형·없는 상품은 거절한다")
    void productOptionConstraints() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                long first = count(statement, "select min(id) from travel_product");
                long second = count(statement, "select min(id) from travel_product where id > " + first);
                String option = """
                        insert into product_option (product_id, option_type, name, price)
                        values (%d, '%s', '%s', %d)
                        """;

                statement.executeUpdate(option.formatted(first, "SINGLE_ROOM", "1인실 추가", 150000));
                statement.executeUpdate(option.formatted(second, "SINGLE_ROOM", "1인실 무료", 0));
                assertThat(count(statement, "select count(*) from product_option where visible")).isEqualTo(2);
                assertRejected(statement, option.formatted(first, "SINGLE_ROOM", "1인실 다시", 1), "23505");
                assertRejected(statement, option.formatted(first, "TOUR", "선택관광", 1), "23514");
                assertRejected(statement, option.formatted(second, "TOUR", "  ", 1), "23514");
                assertRejected(statement, "update product_option set name = '  ' where product_id = " + second, "23514");
                assertRejected(statement, "update product_option set price = -1 where product_id = " + second, "23514");
                assertRejected(statement, option.formatted(-1, "SINGLE_ROOM", "없는 상품", 1), "23503");

                // 판매를 멈추면 같은 행을 숨긴다(번호 그대로).
                long id = count(statement, "select id from product_option where product_id = " + first);
                assertThat(statement.executeUpdate("update product_option set visible = false where id = " + id)).isOne();
                assertThat(count(statement, "select count(*) from product_option where id = %d and not visible".formatted(id)))
                        .isOne();
            }
        }
    }

    @Test
    @DisplayName("예약 옵션은 0원~1억 원과 1~99명 스냅샷을 저장하고 중복·범위 밖·공백 이름·참조 삭제를 거절한다")
    void reservationOptionConstraints() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                long firstProduct = count(statement, "select min(id) from travel_product");
                long secondProduct = count(statement, "select min(id) from travel_product where id > " + firstProduct);
                long firstOption = count(statement, """
                        insert into product_option (product_id, option_type, name, price)
                        values (%d, 'SINGLE_ROOM', '1인실 무료', 0)
                        returning id
                        """.formatted(firstProduct));
                long secondOption = count(statement, """
                        insert into product_option (product_id, option_type, name, price)
                        values (%d, 'SINGLE_ROOM', '1인실 추가', 150000)
                        returning id
                        """.formatted(secondProduct));
                long firstReservation = count(statement,
                        "select id from reservation where booker_email = 'request@example.invalid'");
                long secondReservation = count(statement,
                        "select id from reservation where booker_email = 'confirm@example.invalid'");
                String insertOption = """
                        insert into reservation_option (reservation_id, option_id, name, qty, price)
                        values (%d, %d, '%s', %d, %d)
                        """;

                statement.executeUpdate(insertOption.formatted(firstReservation, firstOption, "1인실 무료", 1, 0));
                statement.executeUpdate(insertOption.formatted(secondReservation, firstOption, "1인실 추가", 99, 100000000));
                assertThat(count(statement, "select count(*) from reservation_option where created_by is null")).isEqualTo(2);
                assertThat(count(statement, """
                        select count(*) from pg_indexes
                        where tablename = 'reservation_option' and indexname = 'reservation_option_option_id_idx'
                        """)).isOne();

                assertRejected(statement, insertOption.formatted(firstReservation, firstOption, "1인실 중복", 1, 0), "23505");
                assertRejected(statement, insertOption.formatted(firstReservation, secondOption, "1인실 음수", 1, -1), "23514");
                assertRejected(statement, insertOption.formatted(firstReservation, secondOption, "1인실 초과", 1, 100000001), "23514");
                assertRejected(statement, insertOption.formatted(firstReservation, secondOption, "1인실 0명", 0, 10000), "23514");
                assertRejected(statement, insertOption.formatted(firstReservation, secondOption, "1인실 100명", 100, 10000), "23514");
                assertRejected(statement, insertOption.formatted(firstReservation, secondOption, "   ", 1, 10000), "23514");
                assertRejected(statement, insertOption.formatted(-1, secondOption, "없는 예약", 1, 10000), "23503");
                assertRejected(statement, insertOption.formatted(firstReservation, -1, "없는 옵션", 1, 10000), "23503");
                assertRejected(statement, "delete from product_option where id = " + firstOption, "23503");
                assertRejected(statement, "delete from reservation where id = " + firstReservation, "23503");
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

    @Test
    @DisplayName("같은 예약에 환불 두 건을 등록하고 금액과 상태별 필수 칸을 검사하며 완료 후 계좌 정보를 지울 수 있다")
    void refundChecksAmountsAndStatusFields() throws SQLException {
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                long reservationId = count(statement,
                        "select id from reservation where booker_email = 'request@example.invalid'");
                long adminId = count(statement, "select id from admin_user where login_id = 'admin'");
                long refundId = count(statement, """
                        insert into refund (reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status)
                        values (%d, 'CUSTOMER', 35000, 5000, 30000, 'PENDING')
                        returning id
                        """.formatted(reservationId));
                assertThat(statement.executeUpdate("""
                        insert into refund (reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status)
                        values (%d, 'MIN_PAX_NOT_MET', 35000, 0, 35000, 'PENDING')
                        """.formatted(reservationId))).isEqualTo(1);
                assertThat(count(statement, """
                        select count(*) from refund where reservation_id = %d and status = 'PENDING'
                        """.formatted(reservationId))).isEqualTo(2);

                String updateRefund = "update refund set %s where id = " + refundId;
                assertRejected(statement, updateRefund.formatted("refund_amount = 30001"), "23514");
                assertRejected(statement, updateRefund.formatted("cancel_fee = 35000, refund_amount = 0"), "23514");
                assertRejected(statement, updateRefund.formatted("cancel_fee = -1000, refund_amount = 36000"), "23514");
                assertRejected(statement, """
                        insert into refund (reservation_id, reason_type, paid_total, refund_amount, status)
                        values (%d, 'CUSTOMER', 35000, 35000, 'PENDING')
                        """.formatted(reservationId), "23502");

                // 받은 돈이 0원이면 금액 등식과 양수 환불액을 함께 만족할 수 없어 임시 복사본에서 등식만 뺀다.
                statement.execute("create temporary table refund_paid_total_test (like refund including constraints)");
                statement.execute("alter table refund_paid_total_test drop constraint refund_amount_matches_fee");
                assertThat(statement.executeUpdate("""
                        insert into refund_paid_total_test select * from refund where id = %d
                        """.formatted(refundId))).isEqualTo(1);
                assertRejected(statement, "update refund_paid_total_test set paid_total = 0", "23514");

                assertRejected(statement, updateRefund.formatted("reservation_id = -1"), "23503");
                assertRejected(statement, updateRefund.formatted("reason_type = 'UNKNOWN'"), "23514");
                assertRejected(statement, updateRefund.formatted("status = 'UNKNOWN'"), "23514");
                assertRejected(statement, updateRefund.formatted("refunded_at = now()"), "23514");
                assertRejected(statement, updateRefund.formatted("processed_by = " + adminId), "23514");
                assertRejected(statement, updateRefund.formatted("refund_bank = '예**행'"), "23514");
                assertRejected(statement, updateRefund.formatted("refund_account = '******00'"), "23514");
                assertRejected(statement, updateRefund.formatted("refund_holder = '예*자'"), "23514");

                assertThat(statement.executeUpdate("""
                        update refund
                        set status = 'DONE', refunded_at = now(), processed_by = %d,
                            refund_bank = '예**행', refund_account = '******00', refund_holder = '예*자'
                        where id = %d
                        """.formatted(adminId, refundId))).isEqualTo(1);
                assertRejected(statement, updateRefund.formatted("refunded_at = null"), "23514");
                assertRejected(statement, updateRefund.formatted("processed_by = null"), "23514");
                assertRejected(statement, updateRefund.formatted("processed_by = -1"), "23503");
                assertThat(statement.executeUpdate(updateRefund.formatted(
                        "refund_bank = null, refund_account = null, refund_holder = null"))).isEqualTo(1);
            }
        }
    }

    private static String insertPayment(long reservationId, String requestId) {
        return """
                insert into payment (reservation_id, payment_type, method, amount, paid_at, request_id)
                values (%d, 'DEPOSIT', 'BANK_TRANSFER', 30000, now(), '%s')
                """.formatted(reservationId, requestId);
    }

    @Test
    @DisplayName("이미 쓰던 DB에서 관리자가 고친(상태만 바꾼 것 포함) 오후 예시 회차나 이름을 바꾼 3번 카테고리가 있으면 16번은 아무것도 바꾸지 않고 멈춘다")
    void experienceSampleStopsOnEditedData() throws Exception {
        String script = Files.readString(Path.of("..", "db", "16_product_experience_values_sample.sql"), StandardCharsets.UTF_8);
        try (PostgreSQLContainer db = TestcontainersConfig.withDbScripts(
                new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE)), true)) {
            db.start();
            try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                    Statement statement = connection.createStatement()) {
                // 준비: 02 규칙대로 만든 2030-01-04(금) 오후 예시 회차 둘. 예약은 없고 14:00은 가격과 메모를 고쳤다
                statement.execute(sampleAfternoon("23001041", "14:00") + sampleAfternoon("23001042", "16:30") + """
                        update departure_price set price = 61000 where departure_id = 23001041 and age_type = 'ADULT';
                        update travel_departure set admin_note = '집결지 변경' where id = 23001041;
                        """);

                assertThatThrownBy(() -> statement.execute(script)).hasMessageContaining("23001041");
                statement.execute("rollback");
                assertThat(count(statement, "select count(*) from travel_departure where id in (23001041, 23001042)"))
                        .isEqualTo(2);
                assertThat(count(statement, "select price from departure_price where departure_id = 23001041 and age_type = 'ADULT'"))
                        .isEqualTo(61000);

                // 고친 회차를 지우면 다시 돌고, 고치지 않은 16:30 회차만 정리된다
                statement.execute("delete from departure_price where departure_id = 23001041; delete from travel_departure where id = 23001041");
                statement.execute(script);
                assertThat(count(statement, "select count(*) from travel_departure where id = 23001042")).isZero();

                // 상태만 바꾼 회차(모객중 → 출발확정)도 고친 회차로 보고 멈춘다. 출발건과 가격이 남는다
                statement.execute(sampleAfternoon("23001042", "16:30")
                        + "update travel_departure set status = 'GUARANTEED' where id = 23001042;");
                assertThatThrownBy(() -> statement.execute(script)).hasMessageContaining("23001042");
                statement.execute("rollback");
                assertThat(count(statement, "select count(*) from travel_departure where id = 23001042 and status = 'GUARANTEED'"))
                        .isEqualTo(1);
                assertThat(count(statement, "select count(*) from departure_price where departure_id = 23001042")).isEqualTo(2);
                statement.execute("delete from departure_price where departure_id = 23001042; delete from travel_departure where id = 23001042");

                // 3번 카테고리가 최상위인데 이름이 「체험」이 아니면 옮기지 않고 멈춘다
                statement.execute("update category set parent_id = null, display_order = 3, name = '기획전' where id = 3");
                assertThatThrownBy(() -> statement.execute(script)).hasMessageContaining("기획전");
                statement.execute("rollback");
                assertThat(count(statement, "select count(*) from category where id = 3 and parent_id is null and name = '기획전'"))
                        .isEqualTo(1);
            }
        }
    }

    /** 02가 요트 체험(상품 2)에 만드는 오후 회차 하나와 그 가격을 그대로 넣는 SQL. */
    private static String sampleAfternoon(String id, String startTime) {
        return """
                insert into travel_departure (id, product_id, departure_date, return_date, start_time, departure_place,
                                              min_pax, max_pax, status)
                values (%1$s, 2, date '2030-01-04', date '2030-01-04', time '%2$s', '전곡항 마리나', 2, 12, 'OPEN');
                insert into departure_price (departure_id, age_type, price, age_rule_text)
                values (%1$s, 'ADULT', 45000, '만 13세 이상'), (%1$s, 'CHILD', 35000, '만 7세 이상 13세 미만');
                """.formatted(id, startTime);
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
