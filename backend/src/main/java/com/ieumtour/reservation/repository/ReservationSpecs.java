package com.ieumtour.reservation.repository;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.common.util.Like;
import com.ieumtour.reservation.dto.AdminReservationSearchCondition;
import com.ieumtour.reservation.entity.Reservation;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

final class ReservationSpecs {

    private ReservationSpecs() {}

    /** 분류별 필터는 AND로, 같은 분류의 복수 코드와 검색 대상은 OR로 엮는다. */
    static Specification<Reservation> adminSearch(AdminReservationSearchCondition filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            String q = filter.q() == null ? "" : filter.q().strip();
            if (!q.isEmpty()) {
                String text = Like.contains(q.toLowerCase(Locale.ROOT));
                Predicate matches = cb.or(
                        cb.like(cb.lower(root.get("reservationNo")), text, Like.ESCAPE),
                        cb.like(cb.lower(root.get("bookerName")), text, Like.ESCAPE));
                if (q.matches("[0-9\\s\\p{Zs}-]+")) {
                    String digits = q.replaceAll("[^0-9]", "");
                    if (!digits.isEmpty()) {
                        matches = cb.or(matches, cb.like(root.get("bookerPhone"), Like.contains(digits), Like.ESCAPE));
                    }
                }
                predicates.add(matches);
            }
            if (hasValues(filter.status())) {
                predicates.add(root.get("status").in(filter.status()));
            }
            if (hasValues(filter.paymentStatus())) {
                predicates.add(root.get("paymentStatus").in(filter.paymentStatus()));
            }
            if (hasValues(filter.channel())) {
                predicates.add(root.get("channel").in(filter.channel()));
            }
            if (filter.productId() != null) {
                predicates.add(cb.equal(root.get("product").get("id"), filter.productId()));
            }
            if (filter.departureDateFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("departure").<LocalDate>get("departureDate"),
                        filter.departureDateFrom()));
            }
            if (filter.departureDateTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("departure").<LocalDate>get("departureDate"),
                        filter.departureDateTo()));
            }
            if (filter.requestedAtFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("requestedAt"),
                        filter.requestedAtFrom().atStartOfDay(KoreaTime.ZONE).toInstant()));
            }
            if (filter.requestedAtTo() != null) {
                predicates.add(cb.lessThan(root.get("requestedAt"),
                        filter.requestedAtTo().plusDays(1).atStartOfDay(KoreaTime.ZONE).toInstant()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /** 값이 있는 분류만 필터에 넣는다. */
    private static boolean hasValues(List<?> values) {
        return values != null && !values.isEmpty();
    }
}
