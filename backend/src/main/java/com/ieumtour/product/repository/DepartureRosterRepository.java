package com.ieumtour.product.repository;

import com.ieumtour.product.dto.AdminDepartureRosterTraveler;
import com.ieumtour.product.dto.DepartureBookedTravelers;
import com.ieumtour.product.dto.DepartureReservationRow;
import com.ieumtour.product.dto.DepartureReservationTotals;
import com.ieumtour.product.dto.DepartureRosterFileRow;
import com.ieumtour.product.dto.ReservationPaidTotals;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.ReservationChannel;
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
 * 입금은 정정하지 않은 행(voidedAt 없음)만 더하고, 여행자와 조인하지 않는다(여행자 수만큼 두 번 더해지지 않게).
 */
public interface DepartureRosterRepository extends Repository<Departure, Long> {

    /** 인쇄(A-23)와 파일(A-25)의 대상과 순서가 같아야 한다. */
    String TRAVELERS = """
            from ReservationTraveler t join t.reservation r
            """;
    String ACTIVE_TRAVELER_FILTER_AND_ORDER = """
            where r.departure.id = :departureId and r.status not in :inactive
            order by r.requestedAt, r.id, t.id
            """;

    /** 인쇄 명단에는 예약번호를 담고 연락처는 읽지 않는다. */
    @Query("""
            select new com.ieumtour.product.dto.AdminDepartureRosterTraveler(
                       r.id, r.reservationNo, t.name, t.ageType, t.birthDate, t.gender)
            """ + TRAVELERS + ACTIVE_TRAVELER_FILTER_AND_ORDER)
    List<AdminDepartureRosterTraveler> findTravelers(
            @Param("departureId") long departureId, @Param("inactive") Collection<ReservationStatus> inactive);

    /**
     * 파일에는 연락처를 담되 비회원 조회에 쓰이는 예약번호는 읽지 않는다.
     * 상품별 1인실과 예약별 해당 옵션은 각각 최대 한 행이다. 지금 숨긴 옵션도 읽고, 선택하지 않은 여행자도 남긴다.
     */
    @Query("""
            select new com.ieumtour.product.dto.DepartureRosterFileRow(
                       r.id, r.status, t.name, t.ageType, t.birthDate, t.gender, t.phone,
                       r.bookerName, r.bookerPhone, r.customerRequest, ro.qty)
            """ + TRAVELERS + """
            left join ProductOption po on po.product = r.product
                and po.optionType = com.ieumtour.product.entity.ProductOptionType.SINGLE_ROOM
            left join ReservationOption ro on ro.reservationId = r.id and ro.optionId = po.id
            """ + ACTIVE_TRAVELER_FILTER_AND_ORDER)
    List<DepartureRosterFileRow> findFileTravelers(
            @Param("departureId") long departureId, @Param("inactive") Collection<ReservationStatus> inactive);

    /** 활성 예약 수와 총액의 합. 여행자와 조인하지 않아 예약 하나가 한 번만 더해진다. */
    @Query("""
            select new com.ieumtour.product.dto.DepartureReservationTotals(count(r), coalesce(sum(r.totalAmount), 0))
            from Reservation r
            where r.departure.id = :departureId and r.status not in :inactive
            """)
    DepartureReservationTotals sumActive(
            @Param("departureId") long departureId, @Param("inactive") Collection<ReservationStatus> inactive);

    /** 예약마다 정정하지 않은 입금의 합과 그중 추가요금({@code extra}). 입금이 없는 예약은 결과에 없다. */
    @Query("""
            select new com.ieumtour.product.dto.ReservationPaidTotals(
                       p.reservationId, sum(p.amount), sum(case when p.type = :extra then p.amount else 0 end))
            from Payment p
            where p.reservationId in :reservationIds and p.voidedAt is null
            group by p.reservationId
            """)
    List<ReservationPaidTotals> sumPaidByReservation(
            @Param("reservationIds") Collection<Long> reservationIds, @Param("extra") Payment.Type extra);

    /** 출발건의 활성 예약 전체에 들어온 정정하지 않은 입금의 합과 그중 추가요금. 입금이 없으면 0. */
    @Query("""
            select new com.ieumtour.product.dto.ReservationPaidTotals(
                       0, coalesce(sum(p.amount), 0), coalesce(sum(case when p.type = :extra then p.amount else 0 end), 0))
            from Payment p, Reservation r
            where r.id = p.reservationId and r.departure.id = :departureId
              and r.status not in :inactive and p.voidedAt is null
            """)
    ReservationPaidTotals sumPaidActive(
            @Param("departureId") long departureId,
            @Param("inactive") Collection<ReservationStatus> inactive,
            @Param("extra") Payment.Type extra);

    /** 이 출발건의 예약 전체(취소·거절 포함)를 목록에 쓰는 칸만 쪽으로. 신청 시각 → 번호 순으로 정해 두고 pageable의 정렬은 쓰지 않는다. */
    @Query(value = """
            select new com.ieumtour.product.dto.DepartureReservationRow(
                       r.id, r.reservationNo, r.requestedAt, r.bookerName, r.bookerPhone,
                       r.paxAdult, r.paxChild, r.paxInfant, r.status, r.paymentStatus, r.totalAmount)
            from Reservation r
            where r.departure.id = :departureId
            order by r.requestedAt, r.id
            """,
            countQuery = "select count(r) from Reservation r where r.departure.id = :departureId")
    Page<DepartureReservationRow> findReservations(@Param("departureId") long departureId, Pageable pageable);

    /**
     * 출발건마다 C-04 예약 인원(#407) — 그 경로(홈페이지)로 들어온 활성 예약의 여행자 수. 좌석 수({@code reserved_pax})와 따로 센다.
     * 예약이 없는 출발건은 줄이 없다(부르는 쪽이 0으로 본다).
     */
    @Query("""
            select new com.ieumtour.product.dto.DepartureBookedTravelers(
                       r.departure.id, sum(r.paxAdult + r.paxChild + r.paxInfant))
            from Reservation r
            where r.departure.id in :departureIds and r.channel = :channel and r.status not in :inactive
            group by r.departure.id
            """)
    List<DepartureBookedTravelers> sumBookedTravelers(
            @Param("departureIds") Collection<Long> departureIds,
            @Param("channel") ReservationChannel channel,
            @Param("inactive") Collection<ReservationStatus> inactive);
}
