package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.CardCancellation;
import com.ieumtour.reservation.entity.Payment;
import java.time.Instant;
import java.util.List;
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
}
