package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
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

    /** 예약을 먼저 잠근 뒤에만 주문을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(OPEN)
    CardPaymentAttempt lockOpen(long reservationId);

    /** 예약을 잠그기 전에는 주문 상태를 읽어 두지 않는다. */
    @Query("select a.reservationId from CardPaymentAttempt a where a.id = :id")
    Long findReservationId(long id);

    /** 예약을 잠근 뒤 끝난 주문까지 포함해 해당 시도의 현재 상태를 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from CardPaymentAttempt a where a.id = :id")
    CardPaymentAttempt lockById(long id);

    /** 바뀐 주문을 DB에 반영한다. */
    CardPaymentAttempt save(CardPaymentAttempt attempt);

    /** 새 주문을 넣기 전에 준비 상태를 해제한다. */
    void flush();

    /** 앞 묶음의 주문이 사라져도 건너뛰지 않도록 마지막 번호 다음부터 읽는다. */
    @Query("""
            select a.id from CardPaymentAttempt a where a.status in (CONFIRMING, CHECK_REQUIRED)
              and a.id > :afterId and a.confirmStartedAt > :after and a.confirmStartedAt <= :through
            order by a.id
            """)
    List<Long> findCheckIds(long afterId, Instant after, Instant through, Pageable batch);

    /** 앞 주문을 조회하는 동안 끝났을 수 있어 호출 직전에 다시 읽는다. */
    CardPaymentAttempt findById(long id);

    record Target(CardPaymentAttempt attempt, PaymentStatus paymentStatus) {}

    /** 예약이 없을 때와 그 예약에 해당 주문이 없을 때를 구분한다. */
    @Query("""
            select a, r.paymentStatus from Reservation r left join CardPaymentAttempt a
              on a.reservationId = r.id and a.orderId = :orderId where r.id = :reservationId
            """)
    Target findForReconciliation(long reservationId, String orderId);
}
