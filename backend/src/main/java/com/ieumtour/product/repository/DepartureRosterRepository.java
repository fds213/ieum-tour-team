package com.ieumtour.product.repository;

import com.ieumtour.product.dto.AdminDepartureRosterTraveler;
import com.ieumtour.product.dto.DepartureReservationTotals;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 출발건 상세(A-23)가 예약 쪽 표(예약·여행자)를 읽는 조회. 읽기만 하고 바꾸지 않는다(AGENTS.md 「수정 범위」).
 * 활성 예약은 {@code inactive}(취소완료·예약불가)에 들지 않는 예약이다.
 */
public interface DepartureRosterRepository extends Repository<Departure, Long> {

    /** 활성 예약의 여행자 전체. 신청 시각 → 예약 번호 → 여행자 번호 순. */
    @Query("""
            select new com.ieumtour.product.dto.AdminDepartureRosterTraveler(
                       r.id, r.reservationNo, t.name, t.ageType, t.birthDate, t.gender)
            from ReservationTraveler t join t.reservation r
            where r.departure.id = :departureId and r.status not in :inactive
            order by r.requestedAt, r.id, t.id
            """)
    List<AdminDepartureRosterTraveler> findTravelers(
            @Param("departureId") long departureId, @Param("inactive") Collection<ReservationStatus> inactive);

    /** 활성 예약 수와 총액의 합. 여행자와 조인하지 않아 예약 하나가 한 번만 더해진다. */
    @Query("""
            select new com.ieumtour.product.dto.DepartureReservationTotals(count(r), coalesce(sum(r.totalAmount), 0))
            from Reservation r
            where r.departure.id = :departureId and r.status not in :inactive
            """)
    DepartureReservationTotals sumActive(
            @Param("departureId") long departureId, @Param("inactive") Collection<ReservationStatus> inactive);

    /** 이 출발건의 예약 전체(취소·거절 포함)를 쪽으로. 신청 시각 → 번호 순으로 정해 두고 pageable의 정렬은 쓰지 않는다. */
    @Query(value = "select r from Reservation r where r.departure.id = :departureId order by r.requestedAt, r.id",
            countQuery = "select count(r) from Reservation r where r.departure.id = :departureId")
    Page<Reservation> findReservations(@Param("departureId") long departureId, Pageable pageable);
}
