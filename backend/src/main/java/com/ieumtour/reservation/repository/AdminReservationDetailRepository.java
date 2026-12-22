package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.dto.AdminReservationDetailResponse.Traveler;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AdminReservationDetailRepository {

    private final EntityManager entityManager;

    /** 관리자에게 표시할 연락처를 포함해 여행자를 연령과 신청 순서로 읽는다. */
    public List<Traveler> findTravelers(long reservationId) {
        return entityManager.createQuery("""
                        select t.ageType, t.name, t.birthDate, t.gender, t.phone, t.email, t.price
                        from ReservationTraveler t where t.reservation.id = :id
                        order by case when t.ageType = ADULT then 0 when t.ageType = CHILD then 1 else 2 end, t.id
                        """, Traveler.class)
                .setParameter("id", reservationId)
                .getResultList();
    }

    /** 정정한 입금도 상세 이력에 표시할 수 있도록 함께 읽는다. */
    public List<PaymentRow> findPayments(long reservationId) {
        return entityManager.createQuery("""
                        select p.id, p.type, p.amount, p.depositorName, p.paidAt, p.voidedAt, p.voidReason
                        from Payment p where p.reservationId = :id
                        order by p.paidAt desc, p.id desc
                        """, PaymentRow.class)
                .setParameter("id", reservationId)
                .getResultList();
    }

    /** 승인을 시작한 카드 주문과 재조회 담당자를 읽는다. */
    public List<CardPaymentRow> findCardPayments(long reservationId) {
        return entityManager.createQuery("""
                        select c.orderId, c.paymentType, c.amount, c.status, c.confirmStartedAt, c.approvedAt,
                               c.resultCode, c.reconciledAt, a.name, c.reconcileReason
                        from CardPaymentAttempt c
                        left join AdminUser a on a.id = c.reconciledBy
                        where c.reservationId = :id
                          and c.status not in (READY, EXPIRED)
                        order by c.confirmStartedAt desc, c.id desc
                        """, CardPaymentRow.class)
                .setParameter("id", reservationId)
                .getResultList();
    }

    /** 상태 이력과 처리 관리자 이름을 최신순으로 읽는다. */
    public List<HistoryRow> findHistory(long reservationId) {
        return entityManager.createQuery("""
                        select h.field, h.fromValue, h.toValue, h.changedByType, h.changedById, a.name, h.reason, h.createdAt
                        from ReservationStatusHistory h
                        left join AdminUser a on h.changedByType = ADMIN and a.id = h.changedById
                        where h.reservation.id = :id
                        order by h.createdAt desc, h.id desc
                        """, HistoryRow.class)
                .setParameter("id", reservationId)
                .getResultList();
    }

    /** 좌석 계산에 쓰는 사이트 설정값을 읽는다. */
    public boolean infantOccupiesSeat() {
        String value = entityManager.createQuery("""
                        select s.settingValue from SiteSetting s where s.settingKey = :key
                        """, String.class)
                .setParameter("key", "infant_occupies_seat")
                .getSingleResultOrNull();
        return !"false".equalsIgnoreCase(value);
    }

    public record PaymentRow(long id, Payment.Type type, long amount, String depositorName, Instant paidAt,
                             Instant voidedAt, String voidReason) {}

    public record CardPaymentRow(String orderId, Payment.Type paymentType, long amount,
                                 CardPaymentAttempt.Status status, Instant confirmStartedAt, Instant approvedAt,
                                 String resultCode, Instant reconciledAt, String reconciledByName,
                                 String reconcileReason) {}

    public record HistoryRow(ReservationStatusHistory.Field field, String fromValue, String toValue,
                             ReservationStatusHistory.Actor changedByType, Long changedById, String changedByName,
                             String reason, Instant createdAt) {}
}
