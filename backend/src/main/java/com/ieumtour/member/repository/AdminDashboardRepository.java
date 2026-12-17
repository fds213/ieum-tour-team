package com.ieumtour.member.repository;

import com.ieumtour.member.dto.DashboardDepartureItem;
import com.ieumtour.member.dto.DashboardRequestItem;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** A-02 조회 전용. 예약·출발건의 저장 메서드는 노출하지 않는다. */
public interface AdminDashboardRepository extends Repository<Reservation, Long> {

    interface Cards {
        /** 미처리 신청 전체 건수. */
        long getRequestedCount();
        /** 미처리 신청 중 가장 오래된 접수 시각. */
        Instant getOldestRequestedAt();
        /** 한국 날짜로 오늘 들어온 신청 건수. */
        long getTodayCount();
        /** 첫 입금 기한이 지난 건수. */
        long getOverdueDepositCount();
        /** 지난 기한을 포함한 잔금 기한 임박 건수. */
        long getBalanceDueSoonCount();
        /** 취소 요청 건수. */
        long getCancelRequestedCount();
        /** 취소 요청 중 가장 이른 접수 시각. */
        Instant getOldestCancelRequestedAt();
        /** 환불을 기다리는 예약 수. */
        long getRefundPendingCount();
    }

    /** 예약 한 행씩 센다. 환불 기록을 연결하면 같은 예약이 여러 번 잡힐 수 있다. */
    @Query("""
            select count(case when r.status = :requested then 1 end) as requestedCount,
                   min(case when r.status = :requested then r.requestedAt end) as oldestRequestedAt,
                   count(case when r.requestedAt >= :today and r.requestedAt < :tomorrow then 1 end) as todayCount,
                   count(case when r.status in :active
                               and r.paymentStatus = com.ieumtour.reservation.entity.PaymentStatus.UNPAID
                               and r.depositDueAt < :asOf then 1 end) as overdueDepositCount,
                   count(case when r.status in :active
                               and r.paymentStatus = com.ieumtour.reservation.entity.PaymentStatus.DEPOSIT_PAID
                               and coalesce(r.balanceDueAt, r.depositDueAt) < :dayEight then 1 end) as balanceDueSoonCount,
                   count(case when r.status = :cancelling then 1 end) as cancelRequestedCount,
                   min(case when r.status = :cancelling then r.cancelRequestedAt end) as oldestCancelRequestedAt,
                   count(case when r.paymentStatus = com.ieumtour.reservation.entity.PaymentStatus.REFUND_PENDING
                              then 1 end) as refundPendingCount
            from Reservation r
            """)
    Cards cards(Instant asOf, Instant today, Instant tomorrow, Instant dayEight,
            ReservationStatus requested, ReservationStatus cancelling, List<ReservationStatus> active);

    /** 가장 오래 기다린 신청부터 읽는다. */
    @Query("""
            select new com.ieumtour.member.dto.DashboardRequestItem(
                r.id, r.reservationNo, r.requestedAt, r.product.name, r.departure.departureDate,
                r.bookerName, r.paxAdult, r.paxChild, r.paxInfant, r.paymentStatus)
            from Reservation r where r.status = :requested
            order by r.requestedAt, r.id
            """)
    List<DashboardRequestItem> requests(ReservationStatus requested, Limit limit);

    /** 출발일 양끝을 포함하며 같은 날은 출발건 번호순으로 읽는다. */
    @Query("""
            select new com.ieumtour.member.dto.DashboardDepartureItem(
                d.id, d.product.name, d.departureDate, d.status, d.reservedPax, d.minPax, d.maxPax)
            from Departure d
            where d.departureDate between :today and :lastDay and d.status not in :excluded
            order by d.departureDate, d.id
            """)
    List<DashboardDepartureItem> departures(LocalDate today, LocalDate lastDay, List<DepartureStatus> excluded, Limit limit);
}
