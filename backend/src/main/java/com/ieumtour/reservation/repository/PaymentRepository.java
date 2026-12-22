package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.Payment;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface PaymentRepository extends Repository<Payment, Long> {

    Payment save(Payment payment);
    /** 정정한 입금과 추가요금도 자동 해제를 막는다. */
    boolean existsByReservationId(long reservationId);

    Optional<Payment> findByReservationIdAndRequestId(long reservationId, UUID requestId);
    Optional<Payment> findByReservationIdAndId(long reservationId, long id);

    /** 이 예약에서 아직 다른 환불에 배정하지 않은 유효 카드 입금만 최근 승인부터 읽는다. */
    @Query("""
            select new com.ieumtour.reservation.repository.PaymentRepository$CardAmount(p.id, p.amount)
            from Payment p
            where p.reservationId = :reservationId and p.method = 'CARD' and p.voidedAt is null
              and not exists (select c.id from CardCancellation c where c.paymentId = p.id)
            order by p.paidAt desc, p.id desc
            """)
    List<CardAmount> findRefundableCards(long reservationId);

    record CardAmount(long paymentId, long amount) {}

    @Query("""
            select coalesce(sum(cast(p.amount as BigDecimal)), 0) from Payment p
            where p.reservationId = :reservationId and p.voidedAt is null
              and (:includeExtra = true or p.type <> :extra)
            """)
    BigDecimal sumActive(long reservationId, boolean includeExtra, Payment.Type extra);
}
