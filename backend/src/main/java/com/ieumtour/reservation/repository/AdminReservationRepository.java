package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.dto.AdminReservationSearchCondition;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationChannel;
import com.ieumtour.reservation.entity.ReservationStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AdminReservationRepository {

    private final EntityManager entityManager;

    /** 목록에 필요한 칸만 조회하고 최신순으로 DB에서 한 쪽을 읽는다. */
    public Page<ListRow> findList(AdminReservationSearchCondition condition, Pageable pageable) {
        Specification<Reservation> spec = ReservationSpecs.adminSearch(condition);
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<ListRow> query = cb.createQuery(ListRow.class);
        Root<Reservation> root = query.from(Reservation.class);
        query.select(cb.construct(ListRow.class,
                        root.get("id"), root.get("reservationNo"), root.get("requestedAt"),
                        root.get("product").get("name"), root.get("departure").get("departureDate"),
                        root.get("bookerName"), root.get("bookerPhone"), root.get("paxAdult"), root.get("paxChild"),
                        root.get("paxInfant"), root.get("totalAmount"), root.get("status"), root.get("paymentStatus"),
                        root.get("channel")))
                .where(spec.toPredicate(root, query, cb))
                .orderBy(cb.desc(root.get("requestedAt")), cb.desc(root.get("id")));
        if (pageable.getOffset() > Integer.MAX_VALUE) {
            return new PageImpl<>(List.of(), pageable, count(spec, cb));
        }
        List<ListRow> rows = entityManager.createQuery(query)
                .setFirstResult((int) pageable.getOffset()).setMaxResults(pageable.getPageSize()).getResultList();
        return PageableExecutionUtils.getPage(rows, pageable, () -> count(spec, cb));
    }

    /** 목록과 같은 조건을 적용한 총 예약 건수를 센다. */
    private long count(Specification<Reservation> spec, CriteriaBuilder cb) {
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<Reservation> root = query.from(Reservation.class);
        query.select(cb.count(root)).where(spec.toPredicate(root, query, cb));
        return entityManager.createQuery(query).getSingleResult();
    }

    /** 연락처를 가리기 전의 내부 조회 결과. */
    public record ListRow(
            long id, String reservationNo, Instant requestedAt, String productName, LocalDate departureDate,
            String bookerName, String bookerPhone, int paxAdult, int paxChild, int paxInfant, long totalAmount,
            ReservationStatus status, PaymentStatus paymentStatus, ReservationChannel channel) {}
}
