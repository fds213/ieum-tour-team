package com.ieumtour.reservation.repository;

import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.Product;
import com.ieumtour.reservation.dto.ReservationDetail.Traveler;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.entity.ReservationTraveler;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ReservationRepository {

    private final EntityManager entityManager;

    /** 상품 ID를 출발건에서 얻을 수 있도록 출발건을 읽는다. 좌석 잠금은 상품 서비스가 맡는다. */
    public Departure findDeparture(long id) {
        return entityManager.find(Departure.class, id);
    }

    /** 출발건을 잠근 뒤 상품을 DB의 최신 값으로 다시 읽는다(#396). */
    public void refreshProduct(Product product) {
        entityManager.refresh(product);
    }

    /** 출발건을 먼저 잠그려고, 예약 행은 잠그지 않고 출발건 번호만 읽는다. */
    public Long findDepartureId(long reservationId) {
        return entityManager.createQuery("select r.departure.id from Reservation r where r.id = :id", Long.class)
                .setParameter("id", reservationId)
                .getSingleResultOrNull();
    }

    /** 검사 중 앞쪽 예약이 사라져도 다음 대상을 건너뛰지 않도록 번호순으로 읽는다. */
    public List<Long> findUnpaidCandidates(long afterId, Instant dueBefore, LocalDate today) {
        return entityManager.createQuery("""
                        select r.id from Reservation r
                        where r.id > :afterId and r.status = REQUESTED and r.paymentStatus = UNPAID
                          and r.paxInfant = 0 and r.depositDueAt < :dueBefore and r.departure.departureDate >= :today
                        order by r.id
                        """, Long.class)
                .setParameter("afterId", afterId)
                .setParameter("dueBefore", dueBefore)
                .setParameter("today", today)
                .setMaxResults(100)
                .getResultList();
    }

    /** 토큰 대조에 쓰는 예약 ID만 먼저 읽는다. */
    public Long findIdByReservationNo(String reservationNo) {
        return entityManager.createQuery("""
                        select r.id from Reservation r where r.reservationNo = :reservationNo
                        """, Long.class)
                .setParameter("reservationNo", reservationNo)
                .getSingleResultOrNull();
    }

    public record MemberRow(String reservationNo, String productName, LocalDate departureDate, Instant requestedAt,
                            ReservationStatus status, PaymentStatus paymentStatus, long totalAmount) {}

    /** 목록과 전체 건수에 같은 회원 조건을 걸고, 신청 시각이 같으면 예약 순번이 큰 것부터 읽는다. */
    public Page<MemberRow> findMemberReservations(long memberId, Pageable pageable) {
        long total = entityManager.createQuery("select count(r) from Reservation r where r.memberId = :memberId", Long.class)
                .setParameter("memberId", memberId).getSingleResult();
        if (pageable.getOffset() >= total || pageable.getOffset() > Integer.MAX_VALUE) {
            return new PageImpl<>(List.of(), pageable, total);
        }
        var rows = entityManager.createQuery("""
                        select r.reservationNo, r.product.name, r.departure.departureDate, r.requestedAt,
                               r.status, r.paymentStatus, r.totalAmount
                        from Reservation r where r.memberId = :memberId
                        order by r.requestedAt desc, r.id desc
                        """, MemberRow.class)
                .setParameter("memberId", memberId)
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        return new PageImpl<>(rows, pageable, total);
    }

    /** 회원에게도 발급하는 신청 직후 토큰으로 회원 예약을 잠그지 않는다. */
    public Long findGuestReservationId(String reservationNo) {
        return entityManager.createQuery("""
                        select r.id from Reservation r where r.memberId is null and r.reservationNo = :reservationNo
                        """, Long.class)
                .setParameter("reservationNo", reservationNo).getSingleResultOrNull();
    }

    /** 회원 전용 상세는 그 회원에게 연결된 예약만 찾는다. */
    public Long findMemberReservationId(long memberId, String reservationNo) {
        return entityManager.createQuery("""
                        select r.id from Reservation r
                        where r.memberId = :memberId and r.reservationNo = :reservationNo
                        """, Long.class)
                .setParameter("memberId", memberId)
                .setParameter("reservationNo", reservationNo)
                .getSingleResultOrNull();
    }

    /** 예약과 상세에 표시할 상품·출발건을 함께 읽는다. */
    public Reservation findDetail(long id) {
        return entityManager.createQuery("""
                        select r from Reservation r join fetch r.departure join fetch r.product where r.id = :id
                        """, Reservation.class)
                .setParameter("id", id)
                .getSingleResultOrNull();
    }

    public record CustomerPayment(Payment.Type type, long amount, Instant paidAt) { }

    /** 정정하지 않은 입금에서 고객에게 보여 줄 세 항목만 입금 순서로 읽는다. */
    public List<CustomerPayment> findCustomerPayments(long reservationId) {
        return entityManager.createQuery("""
                        select p.type, p.amount, p.paidAt from Payment p
                        where p.reservationId = :reservationId and p.voidedAt is null
                        order by p.paidAt, p.id
                        """, CustomerPayment.class)
                .setParameter("reservationId", reservationId)
                .getResultList();
    }

    /** 여행자 연락처를 제외하고 연령·신청 순서로 읽는다. */
    public List<Traveler> findDetailTravelers(long reservationId) {
        return entityManager.createQuery("""
                        select t.ageType, t.name, t.birthDate, t.gender, t.price
                        from ReservationTraveler t where t.reservation.id = :reservationId
                        order by case when t.ageType = ADULT then 0 when t.ageType = CHILD then 1 else 2 end, t.id
                        """, Traveler.class)
                .setParameter("reservationId", reservationId)
                .getResultList();
    }

    /** 상품 상세와 같은 노출 순서로 첫 대표 이미지를 읽는다. */
    public String findThumbnailUrl(long productId) {
        return entityManager.createQuery("""
                        select i.fileUrl from ProductImage i
                        where i.product.id = :productId and i.imageType = THUMBNAIL
                        order by i.displayOrder, i.id
                        """, String.class)
                .setParameter("productId", productId)
                .setMaxResults(1)
                .getSingleResultOrNull();
    }

    /** 예약과 그 예약에 속한 여행자들을 현재 트랜잭션에 저장한다. */
    public void save(Reservation reservation, List<ReservationTraveler> travelers) {
        entityManager.persist(reservation);
        travelers.forEach(entityManager::persist);
    }

    /** 이력과 결제 상태를 안전하게 바꾸도록 예약 행을 잠그고 조회한다. */
    public Reservation findForUpdate(long id) {
        return entityManager.find(Reservation.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    /** 호출자가 이미 잠근 출발건의 소속 예약을 번호 순으로 모두 잠근다. */
    public List<Reservation> findByDepartureForUpdate(long departureId) {
        return entityManager.createQuery("""
                        select r from Reservation r where r.departure.id = :departureId order by r.id
                        """, Reservation.class)
                .setParameter("departureId", departureId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    /** 마지막 여행완료 시각을 돌려준다. 완료 이력이 없으면 null이다. */
    public Instant lastCompletedAt(long id) {
        return entityManager.createQuery("""
                        select max(h.createdAt) from ReservationStatusHistory h
                        where h.reservation.id = :id and h.field = :field
                          and h.fromValue = 'CONFIRMED' and h.toValue = 'COMPLETED'
                        """, Instant.class)
                .setParameter("id", id)
                .setParameter("field", ReservationStatusHistory.Field.STATUS)
                .getSingleResult();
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

    /** 예약번호와 예약자 휴대폰이 모두 맞는 비회원 예약의 ID를 읽는다(C-12). */
    public Optional<Long> findIdByBooker(String reservationNo, String bookerPhone) {
        return Optional.ofNullable(entityManager.createQuery("""
                        select r.id from Reservation r
                        where r.reservationNo = :reservationNo and r.bookerPhone = :bookerPhone and r.memberId is null
                        """, Long.class)
                .setParameter("reservationNo", reservationNo)
                .setParameter("bookerPhone", bookerPhone)
                .getSingleResultOrNull());
    }
}
