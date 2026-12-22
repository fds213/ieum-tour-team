package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.RefundStatus;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface RefundRepository extends Repository<Refund, Long> {

    Refund save(Refund refund);

    Optional<Refund> findById(long id);

    /** 예약 행을 잠그기 전에 어느 예약의 환불인지만 읽는다. 환불 행은 잠근 뒤에 읽어야 최신 상태다. */
    @Query("select r.reservationId from Refund r where r.id = :id")
    Optional<Long> findReservationId(long id);

    long countByReservationIdAndStatus(long reservationId, RefundStatus status);

    /** 목록에 필요한 칸만 읽는다. 정렬은 호출하는 쪽이 Pageable로 정한다. 계좌 칸은 읽지 않는다. */
    @Query(value = """
            select new com.ieumtour.reservation.repository.RefundRepository$Row(
                r.id, r.reservationId, v.reservationNo, r.reasonType, r.paidTotal, r.cancelFee, r.refundAmount,
                r.status, r.refundedAt, v.paymentMethod)
            from Refund r join Reservation v on v.id = r.reservationId
            where r.status = :status
            """,
            countQuery = "select count(r) from Refund r where r.status = :status")
    Page<Row> findList(RefundStatus status, Pageable pageable);

    /** 목록의 한 줄. */
    record Row(long id, long reservationId, String reservationNo, Refund.ReasonType reasonType, long paidTotal,
               long cancelFee, long refundAmount, RefundStatus status, Instant refundedAt, PaymentMethod paymentMethod) {}
}
