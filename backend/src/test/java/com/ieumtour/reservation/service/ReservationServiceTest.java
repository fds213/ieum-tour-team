package com.ieumtour.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.dto.ReservationSaveCommand;
import com.ieumtour.reservation.dto.ReservationSaveCommand.Traveler;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import com.ieumtour.support.TestcontainersConfig;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfig.class)
@Sql(scripts = "/product/fixtures.sql", executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = "/product/cleanup.sql", executionPhase = AFTER_TEST_CLASS)
class ReservationServiceTest {

    @Autowired
    ReservationService service;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    EntityManager entityManager;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("예약을 저장하면 연령별 인원, 여행자별 확정 가격과 첫 예약접수 이력이 함께 남는다")
    void savesReservationAndHistory() {
        Long reservationId = transaction.execute(status -> saveReservationAndHistory("IE-261201-TST001"));

        assertThat(jdbc.queryForList("""
                select pax_adult, pax_child, pax_infant, occupied_seats, total_amount, status, payment_status
                from reservation where id = ?
                """, reservationId)).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("pax_adult", 2)
                    .containsEntry("pax_child", 1)
                    .containsEntry("pax_infant", 1)
                    .containsEntry("occupied_seats", 4)
                    .containsEntry("total_amount", 1500000L)
                    .containsEntry("status", "REQUESTED")
                    .containsEntry("payment_status", "UNPAID");
        });
        assertThat(jdbc.queryForList("""
                select name, age_type, price from reservation_traveler where reservation_id = ?
                """, reservationId)).extracting(row -> row.get("name"), row -> row.get("age_type"), row -> row.get("price"))
                .containsExactlyInAnyOrder(
                        tuple("성인 하나", "ADULT", 500000L),
                        tuple("성인 둘", "ADULT", 500000L),
                        tuple("아동 하나", "CHILD", 450000L),
                        tuple("유아 하나", "INFANT", 50000L));
        assertThat(jdbc.queryForList("""
                select h.field, h.from_value, h.to_value, h.changed_by_type,
                       h.created_at = r.requested_at as same_time
                from reservation_status_history h
                join reservation r on r.id = h.reservation_id
                where h.reservation_id = ?
                """, reservationId)).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("field", "STATUS")
                    .containsEntry("from_value", null)
                    .containsEntry("to_value", "REQUESTED")
                    .containsEntry("changed_by_type", "CUSTOMER")
                    .containsEntry("same_time", true);
        });
    }

    @Test
    @DisplayName("첫 이력을 DB에 기록한 뒤 신청 트랜잭션이 실패하면 세 테이블 모두 롤백된다")
    void rollsBackReservationAndHistory() {
        AtomicLong reservationId = new AtomicLong();
        IllegalStateException failure = new IllegalStateException("신청 트랜잭션 실패");

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            reservationId.set(saveReservationAndHistory("IE-261201-TST002"));
            entityManager.flush();
            assertThat(savedRowCounts(reservationId.get())).containsExactly(1L, 4L, 1L);
            throw failure;
        })).isSameAs(failure);

        assertThat(savedRowCounts(reservationId.get())).containsExactly(0L, 0L, 0L);
    }

    @Test
    @DisplayName("releaseSeats는 저장된 0을 값으로 쓰고 null인 미기록 예약만 현재 유아 좌석 설정으로 계산한다")
    void releaseSeatsDistinguishesZeroFromNull() {
        long zeroId = transaction.execute(status -> service.saveReservation(command("IE-261201-TST003", 0)));
        long nullId = transaction.execute(status -> service.saveReservation(command("IE-261201-TST004", 4)));
        jdbc.update("update reservation set occupied_seats = null where id = ?", nullId);
        int initial = jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class);
        try {
            jdbc.update("update travel_departure set reserved_pax = 10 where id = 1011");
            jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'false')");

            transaction.executeWithoutResult(status -> service.releaseSeats(service.lockForRefund(zeroId)));
            assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class))
                    .isEqualTo(10);

            transaction.executeWithoutResult(status -> service.releaseSeats(service.lockForRefund(nullId)));
            assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class))
                    .isEqualTo(7);

            jdbc.update("update site_setting set setting_value = 'true' where setting_key = 'infant_occupies_seat'");
            transaction.executeWithoutResult(status -> service.releaseSeats(service.lockForRefund(nullId)));
            assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class))
                    .isEqualTo(3);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
            jdbc.update("delete from reservation_traveler where reservation_id in (?, ?)", zeroId, nullId);
            jdbc.update("delete from reservation where id in (?, ?)", zeroId, nullId);
            jdbc.update("update travel_departure set reserved_pax = ? where id = 1011", initial);
        }
    }

    /** 신청 서비스가 두 저장 메서드를 같은 트랜잭션에서 부르는 순서로 실행한다. */
    private long saveReservationAndHistory(String reservationNo) {
        long reservationId = service.saveReservation(command(reservationNo, 4));
        service.saveInitialStatusHistory(reservationId);
        return reservationId;
    }

    /** 성인 2·아동 1·유아 1 저장 명령을 만든다. */
    private ReservationSaveCommand command(String reservationNo, int occupiedSeats) {
        var travelers = List.of(
                new Traveler(AgeType.ADULT, "성인 하나", LocalDate.of(1990, 1, 1), Gender.FEMALE,
                        "01000000001", "adult1@example.test", 500000L),
                new Traveler(AgeType.ADULT, "성인 둘", LocalDate.of(1991, 1, 1), Gender.MALE,
                        "01000000002", "adult2@example.test", 500000L),
                new Traveler(AgeType.CHILD, "아동 하나", LocalDate.of(2018, 1, 1), Gender.FEMALE,
                        "01000000003", "child@example.test", 450000L),
                new Traveler(AgeType.INFANT, "유아 하나", LocalDate.of(2025, 1, 1), Gender.MALE,
                        "01000000004", "infant@example.test", 50000L));
        return new ReservationSaveCommand(reservationNo, 1011, PaymentPlan.FULL, "시험 예약자", "01000000000",
                "booker@example.test", 1500000L, 1500000L, Instant.parse("2026-12-02T03:00:00Z"),
                null, null, false, travelers, occupiedSeats);
    }

    /** 주어진 예약에 속하는 예약·여행자·상태 이력 행의 개수를 차례대로 읽는다. */
    private List<Long> savedRowCounts(long reservationId) {
        return List.of(
                jdbc.queryForObject("select count(*) from reservation where id = ?", Long.class, reservationId),
                jdbc.queryForObject("select count(*) from reservation_traveler where reservation_id = ?", Long.class, reservationId),
                jdbc.queryForObject("select count(*) from reservation_status_history where reservation_id = ?", Long.class, reservationId));
    }
}
