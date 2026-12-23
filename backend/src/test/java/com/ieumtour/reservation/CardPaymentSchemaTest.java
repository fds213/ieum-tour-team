package com.ieumtour.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ieumtour.support.TestcontainersConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class CardPaymentSchemaTest {

    @Container
    private final PostgreSQLContainer db = new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE));
    private Connection connection;
    private Statement sql;

    // 26번까지 허용된 무통장 입금의 중복 식별값과 환불을 남긴 채 27번을 적용한다.
    @BeforeEach
    void migrate() throws Exception {
        connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
        sql = connection.createStatement();
        Path scripts = Path.of("..", "db");
        try (var files = Files.list(scripts)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".sql") && !name.endsWith("_sample.sql") && name.compareTo("27_") < 0) {
                    sql.execute(Files.readString(file));
                }
            }
        }
        Path fixtures = Path.of("src", "test", "resources");
        sql.execute(Files.readString(fixtures.resolve("member/fixtures.sql")));
        sql.execute(Files.readString(fixtures.resolve("reservation/apply-fixtures.sql")));
        sql.execute("""
                insert into reservation (id, reservation_no, departure_id, product_id, channel, payment_plan,
                    booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant,
                    total_amount, deposit_amount, deposit_due_at, balance_due_at)
                select i, 'test-' || i, 4001, 401, 'WEB', 'DEPOSIT', '시험', '01000000000', 'test@example.invalid',
                    1, 0, 0, 100000, 30000, now(), now() + interval '7 days' from generate_series(1, 3) i;
                update reservation set channel = 'PHONE', cash_receipt_requested = true where id = 3;
                insert into payment (reservation_id, payment_type, method, amount, paid_at, request_id)
                    values (3, 'DEPOSIT', 'BANK_TRANSFER', 30000, now(), gen_random_uuid());
                insert into payment (reservation_id, payment_type, method, amount, paid_at, request_id, recorded_by,
                    depositor_name, voided_at, voided_by, void_reason)
                    values (3, 'EXTRA', 'BANK_TRANSFER', 5000, now(), gen_random_uuid(), 9001, '시험', now(), 9001, '정정');
                update payment set pg_tid = 'key-1' where reservation_id = 3;
                insert into refund (reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status)
                    values (3, 'CUSTOMER', 30000, 0, 30000, 'PENDING');
                create temporary table old_reservations as table reservation;
                create temporary table old_payments as table payment;
                create temporary table old_refunds as table refund;
                """);
        sql.execute(Files.readString(scripts.resolve("27_card_payment_tables.sql")));
    }

    // 임시 표와 함께 시험 연결을 닫는다.
    @AfterEach
    void close() throws SQLException {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    @DisplayName("기존 예약·무통장 입금·환불이 보존되고 웹에서 현금영수증을 신청하지 않은 예약만 카드를 고른다")
    void existingRowsAndMethod() throws SQLException {
        for (String query : new String[]{"select *, 'BANK_TRANSFER'::varchar from old_reservations except table reservation",
                "select *, null::bigint from old_payments except table payment",
                "table old_refunds except table refund"}) {
            try (var rows = sql.executeQuery(query)) {
                assertThat(rows.next()).as(query).isFalse();
            }
        }
        assertThat(sql.executeUpdate("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at, request_id)
                    values (3, 'EXTRA', 'BANK_TRANSFER', 1000, now(), gen_random_uuid())
                """)).isOne();
        reject("23502", "update reservation set payment_method = null");
        reject("23514", "update reservation set payment_method = 'OTHER'");
        reject("23514", "update reservation set payment_method = 'CARD', channel = 'PHONE' where id = 1");
        reject("23514", "update reservation set payment_method = 'CARD', cash_receipt_requested = true where id = 1");
        assertThat(sql.executeUpdate("update reservation set payment_method = 'CARD' where id in (1, 2)")).isEqualTo(2);
    }

    @Test
    @DisplayName("기존 무통장 입금의 중복 식별값을 보존하고 예약이 달라도 카드 입금끼리만 중복을 막는다")
    void duplicateBankPgTid() throws SQLException {
        try (var rows = sql.executeQuery("select count(*) from payment where method = 'BANK_TRANSFER' and pg_tid = 'key-1'")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getInt(1)).isEqualTo(2);
        }
        assertThat(sql.executeUpdate("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at, request_id, pg_tid)
                    values (3, 'EXTRA', 'BANK_TRANSFER', 1000, now(), gen_random_uuid(), 'key-1')
                """)).isOne();
        approvedOrders();
        assertThat(sql.executeUpdate("""
                update card_payment_attempt set reservation_id = 2, payment_type = 'DEPOSIT', amount = 30000 where id = 12
                """)).isOne();
        payments();
        try (var rows = sql.executeQuery("select pg_tid from payment where id = 21")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getString("pg_tid")).isEqualTo("key-1");
        }
        reject("23505", "update payment set pg_tid = 'key-1' where reservation_id = 2");
    }

    @Test
    @DisplayName("미완료 주문은 예약당 하나다. 취소 시작 시각은 첫 요청보다 빠를 수 없고 만료·실패 뒤 새 주문을 받는다")
    void openAttempt() throws SQLException {
        sql.executeUpdate("update reservation set payment_method = 'CARD' where id in (1, 2)");
        String prepare = """
                insert into card_payment_attempt (reservation_id, order_id, payment_type, amount, due_at, expires_at, status)
                values (%d, gen_random_uuid(), 'FULL', 100, now(), now() + interval '10 minutes', 'READY')
                """;
        String ready = prepare.formatted(1);
        sql.executeUpdate(ready);
        reject("23505", ready);
        sql.executeUpdate("update card_payment_attempt set status = 'EXPIRED'");
        sql.executeUpdate(ready);
        String reconcile = "reconcile_reason = '확인', reconciled_by = 9001, reconciled_at = now()";
        String cancel = "unmatched_cancel_started_at = now(), unmatched_cancel_requested_at = now()";
        for (String field : new String[]{"request_id = gen_random_uuid()", "payment_key = 'key'",
                "confirm_started_at = now()", "unmatched_cancel_started_at = now()", reconcile}) {
            reject("23514", "update card_payment_attempt set " + field + " where status = 'READY'");
            reject("23514", "update card_payment_attempt set " + field + " where status = 'EXPIRED'");
        }
        String change = "update card_payment_attempt set %s where reservation_id = 1 and status <> 'EXPIRED'";
        for (String field : new String[]{"amount = 99", "payment_type = 'EXTRA'", "status = 'CONFIRMING'",
                "approved_at = now()", "order_id = ' '", "order_id = ' first'", "result_code = 'NO_RESPONSE'"}) {
            reject("23514", change.formatted(field));
        }
        reject("23503", change.formatted("reservation_id = -1"));
        sql.executeUpdate(change.formatted("status = 'CONFIRMING', payment_key = 'key', request_id = gen_random_uuid(),"
                + " confirm_started_at = now()"));
        // 승인 요청 칸을 채워 두어 상태 코드 제약만 검사한다.
        reject("23514", change.formatted("status = 'UNKNOWN'"));
        reject("23514", change.formatted("status = 'EXPIRED'"));
        reject("23514", change.formatted(reconcile + ", " + cancel));
        reject("23505", ready);
        assertThat(sql.executeUpdate(prepare.formatted(2))).isOne();
        sql.executeUpdate(change.formatted("status = 'CHECK_REQUIRED', result_code = 'RESULT_MISMATCH'"));
        reject("23514", change.formatted("result_code = ' '"));
        reject("23505", ready);
        reject("23514", change.formatted(cancel));
        sql.executeUpdate(change.formatted(reconcile));
        reject("23514", change.formatted("unmatched_cancel_started_at = now()"));
        reject("23514", change.formatted("unmatched_cancel_requested_at = now()"));
        assertThat(sql.executeUpdate(change.formatted(cancel))).isOne();
        String restart = "unmatched_cancel_started_at = unmatched_cancel_requested_at ";
        reject("23514", change.formatted(restart + "- interval '1 second'"));
        assertThat(sql.executeUpdate(change.formatted(restart + "+ interval '5 minutes'"))).isOne();
        reject("23514", change.formatted("status = 'APPROVED', approved_at = now(), result_code = null"));
        sql.executeUpdate(change.formatted("status = 'FAILED'"));
        reject("23514", change.formatted("approved_at = now()"));
        assertThat(sql.executeUpdate(ready)).isOne();
    }

    @Test
    @DisplayName("취소를 시작한 주문이 있는 DB에도 취소 잔액 칸을 더하고, 잔액은 취소 키의 기준 시각이 있을 때 0보다 큰 값만 받는다")
    void unmatchedBalance() throws Exception {
        sql.executeUpdate("""
                insert into card_payment_attempt (reservation_id, order_id, payment_type, amount, due_at, expires_at,
                    status, payment_key, request_id, confirm_started_at, reconcile_reason, reconciled_by, reconciled_at,
                    unmatched_cancel_started_at, unmatched_cancel_requested_at)
                values (1, 'started', 'FULL', 100, now(), now(), 'CHECK_REQUIRED', 'key-1', gen_random_uuid(), now(),
                        '확인', 9001, now(), now(), now()),
                    (2, 'other', 'FULL', 100, now(), now(), 'CHECK_REQUIRED', 'key-2', gen_random_uuid(), now(),
                        null, null, null, null, null)
                """);
        sql.execute(Files.readString(Path.of("..", "db", "31_card_unmatched_cancel_balance.sql")));
        String change = "update card_payment_attempt set %s where reservation_id = 1";
        assertThat(sql.executeUpdate("update card_payment_attempt set amount = 200 where unmatched_cancel_balance is null"))
                .isEqualTo(2);
        reject("23514", change.formatted("unmatched_cancel_balance = 0"));
        reject("23514", "update card_payment_attempt set unmatched_cancel_balance = 1 where reservation_id = 2");
        assertThat(sql.executeUpdate(change.formatted("unmatched_cancel_balance = 1"))).isOne();
        reject("23514", change.formatted("unmatched_cancel_started_at = null, unmatched_cancel_requested_at = null"));
        assertThat(sql.executeUpdate(change.formatted("unmatched_cancel_balance = null"))).isOne();
    }

    @Test
    @DisplayName("승인 식별값은 중복되지 않고 재조회 기록·승인 시각이 상태에 맞아야 한다")
    void attemptFields() throws SQLException {
        approvedOrders();
        String change = "update card_payment_attempt set %s where id = 12";
        reject("23505", change.formatted("id = 11, reservation_id = 2"));
        for (String field : new String[]{"reservation_id", "order_id", "payment_type", "amount", "due_at",
                "expires_at", "status", "created_at", "updated_at"}) {
            reject("23502", change.formatted(field + " = null"));
        }
        for (String key : new String[]{"order_id", "payment_key", "request_id"}) {
            reject("23505", change.formatted(key + " = (select " + key + " from card_payment_attempt where id = 11)"));
        }
        for (String field : new String[]{"payment_key = null", "payment_key = ' '", "confirm_started_at = null",
                "request_id = null", "approved_at = null", "unmatched_cancel_started_at = now()",
                "payment_key = ' key-1 '", "payment_key = chr(9)", "result_code = 'NO_RESPONSE'",
                "reconcile_reason = '확인'", "reconciled_by = 9001", "reconciled_at = now()"}) {
            reject("23514", change.formatted(field));
        }
        sql.executeUpdate(change.formatted("reconcile_reason = '승인 확인', reconciled_by = 9001, reconciled_at = now()"));
        reject("23514", change.formatted("reconcile_reason = chr(10)"));
        reject("23514", change.formatted("reconciled_at = null"));
        reject("23514", change.formatted("reconcile_reason = ' '"));
        reject("23503", change.formatted("reconciled_by = -1"));
    }

    @Test
    @DisplayName("한 주문은 같은 예약의 카드 입금 한 건에만 연결되고 수동 등록·정정·추가요금은 받지 않는다")
    void cardPayment() throws SQLException {
        approvedOrders();
        payments();
        String change = "update payment set %s where id = 22";
        reject("23505", change.formatted("card_payment_attempt_id = 11"));
        reject("23505", change.formatted("pg_tid = 'key-1'"));
        reject("23503", change.formatted("reservation_id = 2"));
        for (String field : new String[]{"method = 'OTHER'", "method = 'BANK_TRANSFER'", "pg_tid = null",
                "pg_tid = ' '", "pg_tid = 'key-1 '", "card_payment_attempt_id = null", "payment_type = 'EXTRA'", "recorded_by = 9001",
                "request_id = gen_random_uuid()", "depositor_name = '시험'", "voided_at = now()",
                "voided_by = 9001", "void_reason = '정정'"}) {
            reject("23514", change.formatted(field));
        }
    }

    @Test
    @DisplayName("환불 하나를 입금 두 건에 나눠 취소하며 요청번호·거래번호·완료 시각을 검사한다")
    void cancellation() throws SQLException {
        approvedOrders();
        payments();
        sql.execute("""
                insert into refund (id, reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status)
                    values (31, 1, 'CUSTOMER', 100000, 10000, 90000, 'PENDING');
                insert into card_cancellation (refund_id, payment_id, amount, status, request_id)
                    values (31, 22, 70000, 'PENDING', gen_random_uuid()), (31, 21, 20000, 'PENDING', gen_random_uuid());
                """);
        String change = "update card_cancellation set %s where payment_id = 21";
        reject("23505", change.formatted("id = (select id from card_cancellation where payment_id = 22)"));
        reject("23505", change.formatted("payment_id = 22"));
        reject("23505", change.formatted("request_id = (select request_id from card_cancellation where payment_id = 22)"));
        for (String field : new String[]{"request_id", "refund_id", "payment_id", "amount", "status", "created_at", "updated_at"}) {
            reject("23502", change.formatted(field + " = null"));
        }
        for (String field : new String[]{"refund_id", "payment_id", "created_by", "updated_by"}) {
            reject("23503", change.formatted(field + " = -1"));
        }
        for (String field : new String[]{"amount = 0", "transaction_key = 'txn'", "canceled_at = now()",
                "started_at = now()", "requested_at = now()", "processed_by = 9001", "status = 'PROCESSING'"}) {
            reject("23514", change.formatted(field));
        }
        sql.executeUpdate("update card_cancellation set status = 'PROCESSING', started_at = now()");
        reject("23514", change.formatted("status = 'UNKNOWN'"));
        sql.executeUpdate("update card_cancellation set status = 'CHECK_REQUIRED', result_code = 'NO_RESPONSE'");
        reject("23514", change.formatted("result_code = ' '"));
        reject("23514", change.formatted("started_at = null"));
        sql.executeUpdate("update card_cancellation set status = 'PROCESSING', started_at = now(), requested_at = now()");
        assertThat(sql.executeUpdate("""
                update card_cancellation set status = 'DONE', processed_by = 9001, result_code = null,
                    transaction_key = 'txn-' || payment_id, canceled_at = now()
                """)).isEqualTo(2);
        reject("23505", change.formatted("transaction_key = 'txn-22'"));
        for (String field : new String[]{"transaction_key = 'txn-22' || chr(10)", "transaction_key = ' '",
                "transaction_key = null", "result_code = 'NO_RESPONSE'", "canceled_at = null", "processed_by = null"}) {
            reject("23514", change.formatted(field));
        }
        reject("23503", change.formatted("processed_by = -1"));
    }

    // 예약 1의 예약금과 잔금 승인을 준비한다. 예약 2는 다른 예약 연결을 검사할 때 쓴다.
    private void approvedOrders() throws SQLException {
        sql.executeUpdate("update reservation set payment_method = 'CARD', cash_receipt_requested = false where id in (1, 2)");
        assertThat(sql.executeUpdate("""
                insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at, expires_at,
                    status, payment_key, request_id, confirm_started_at, approved_at)
                values (11, 1, 'first', 'DEPOSIT', 30000, now(), now(), 'APPROVED', 'key-1', gen_random_uuid(), now(), now()),
                       (12, 1, 'second', 'BALANCE', 70000, now(), now() + interval '10 minutes', 'READY', null, null, null, null)
                """)).isEqualTo(2);
        sql.executeUpdate("""
                update card_payment_attempt set status = 'APPROVED', payment_key = 'key-2', request_id = gen_random_uuid(),
                    confirm_started_at = now(), approved_at = now() where id = 12
                """);
    }

    // 승인 두 건을 각각 입금으로 기록한다.
    private void payments() throws SQLException {
        assertThat(sql.executeUpdate("""
                insert into payment (id, reservation_id, payment_type, method, amount, paid_at, pg_tid, card_payment_attempt_id)
                select id + 10, reservation_id, payment_type, 'CARD', amount, approved_at, payment_key, id
                from card_payment_attempt
                """)).isEqualTo(2);
    }

    // 예상한 제약 위반으로 거절됐는지 PostgreSQL 오류 코드로 확인한다.
    private void reject(String state, String query) {
        SQLException error = assertThrows(SQLException.class, () -> sql.executeUpdate(query), query);
        assertThat(error.getSQLState()).as(query).isEqualTo(state);
    }
}
