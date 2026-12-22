package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.CardCancellation;
import com.ieumtour.reservation.entity.Payment;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface CardCancellationRepository extends Repository<CardCancellation, Long> {

    /** 환불과 같은 트랜잭션에서 입금 한 건의 취소 금액을 저장한다. */
    CardCancellation save(CardCancellation cancellation);

    /** 환불 한 쪽의 표시용 칸만 승인 역순으로 읽는다. */
    @Query("""
            select new com.ieumtour.reservation.repository.CardCancellationRepository$Row(
                c.refundId, p.type, c.amount, c.status, c.startedAt, c.canceledAt, c.resultCode)
            from CardCancellation c join Payment p on p.id = c.paymentId
            where c.refundId in :refundIds
            order by c.refundId, p.paidAt desc, p.id desc
            """)
    List<Row> findList(List<Long> refundIds);

    record Row(long refundId, Payment.Type paymentType, long amount, CardCancellation.Status status,
               Instant startedAt, Instant canceledAt, String resultCode) {}

    /** 환불을 잠근 뒤 배분한 순서대로 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<CardCancellation> findByRefundIdOrderById(long refundId);

    /** 다른 취소에 쓴 거래번호를 다시 받으면 완료로 저장할 수 없다. */
    boolean existsByTransactionKey(String key);

    /** 입금과 승인 주문의 예약·금액·종류·결제 식별값이 모두 맞는지 확인한다. */
    @Query("""
            select new com.ieumtour.reservation.repository.CardCancellationRepository$Charge(a.orderId, a.paymentKey, p.amount)
            from Payment p join CardPaymentAttempt a on a.id = p.cardPaymentAttemptId and a.reservationId = p.reservationId
            where p.id = :paymentId and p.reservationId = :reservationId and p.method = 'CARD'
              and a.status = APPROVED and p.pgTid = a.paymentKey and p.amount = a.amount and p.type = a.paymentType
            """)
    Charge charge(long reservationId, long paymentId);

    record Charge(String orderId, String paymentKey, long amount) {
        /** 업체 식별값을 기록하지 않는다. */
        @Override
        public String toString() {
            return "Charge";
        }
    }
}
