package com.ieumtour.reservation.repository;

import com.ieumtour.product.entity.Departure;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.entity.ReservationTraveler;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ReservationRepository {

    private final EntityManager entityManager;

    /** 상품 ID를 출발건에서 얻을 수 있도록 출발건을 읽는다. 좌석 잠금은 상품 서비스가 맡는다. */
    public Departure findDeparture(long id) {
        return entityManager.find(Departure.class, id);
    }

    /** 예약과 그 예약에 속한 여행자들을 현재 트랜잭션에 저장한다. */
    public void save(Reservation reservation, List<ReservationTraveler> travelers) {
        entityManager.persist(reservation);
        travelers.forEach(entityManager::persist);
    }

    /** 이력을 중복 기록하지 않도록 예약 행을 잠그고 조회한다. */
    public Reservation findForHistory(long id) {
        return entityManager.find(Reservation.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    /** 해당 예약에 기존 예약 상태 이력이 있는지 확인한다. */
    public boolean hasStatusHistory(long reservationId) {
        return !entityManager.createQuery("""
                        select h.id from ReservationStatusHistory h
                        where h.reservation.id = :reservationId and h.field = :field
                        """, Long.class)
                .setParameter("reservationId", reservationId)
                .setParameter("field", ReservationStatusHistory.Field.STATUS)
                .setMaxResults(1)
                .getResultList().isEmpty();
    }

    /** 상태 이력을 현재 트랜잭션에 저장한다. */
    public void saveHistory(ReservationStatusHistory history) {
        entityManager.persist(history);
    }

    /** 예약번호와 예약자 휴대폰이 모두 맞는 예약의 ID를 읽는다(C-12). */
    public Optional<Long> findIdByBooker(String reservationNo, String bookerPhone) {
        return Optional.ofNullable(entityManager.createQuery("""
                        select r.id from Reservation r
                        where r.reservationNo = :reservationNo and r.bookerPhone = :bookerPhone
                        """, Long.class)
                .setParameter("reservationNo", reservationNo)
                .setParameter("bookerPhone", bookerPhone)
                .getSingleResultOrNull());
    }
}
