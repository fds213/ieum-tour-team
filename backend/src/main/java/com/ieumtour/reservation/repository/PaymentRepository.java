package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.Payment;
import java.math.BigDecimal;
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

    @Query("""
            select coalesce(sum(cast(p.amount as BigDecimal)), 0) from Payment p
            where p.reservationId = :reservationId and p.voidedAt is null
              and (:includeExtra = true or p.type <> :extra)
            """)
    BigDecimal sumActive(long reservationId, boolean includeExtra, Payment.Type extra);
}
