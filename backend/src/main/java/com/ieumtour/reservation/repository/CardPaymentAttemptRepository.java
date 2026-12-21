package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.CardPaymentAttempt;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface CardPaymentAttemptRepository extends Repository<CardPaymentAttempt, Long> {
    String OPEN = """
            select a from CardPaymentAttempt a where a.reservationId = :reservationId
              and a.status in (READY, CONFIRMING, CHECK_REQUIRED)
            """;

    /** 예약 상세에서 아직 끝나지 않은 주문 한 건만 확인한다. */
    @Query(OPEN)
    CardPaymentAttempt findOpen(long reservationId);
}
