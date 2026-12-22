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

    /** 승인할 때 본인 예약에 속한 주문만 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from CardPaymentAttempt a where a.reservationId = :reservationId and a.orderId = :orderId")
    CardPaymentAttempt lockOrder(long reservationId, String orderId);

    /** 결과 조회는 잠금 없이 끝난 주문도 읽는다. */
    CardPaymentAttempt findByReservationIdAndOrderId(long reservationId, String orderId);

    /** 아직 행에 없는 결제 키도 승인 시작을 커밋할 때까지 직렬화한다. 506은 카드 승인 전용이다. */
    @Query(value = "select 1 from pg_advisory_xact_lock(506, :keyHash)", nativeQuery = true)
    int lockPaymentKey(int keyHash);

    /** 다른 주문에 먼저 저장한 결제 식별값은 재사용할 수 없다. */
    boolean existsByPaymentKey(String paymentKey);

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
