package com.ieumtour.product.repository;

import com.ieumtour.product.dto.BookableSummary;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.DepartureStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 출발건 조회. 쿼리는 JPQL(엔티티와 필드 이름으로 쓰는 SQL)이다 — 표·칸 이름이 아니라 {@code Departure}·{@code departureDate}.
 *
 * <p>"보이는 출발건"과 "예약할 수 있는 출발건"의 뜻(product.md 1장)은 아래 두 조각에만 적고, 모든 쿼리가 이 조각을 함께 쓴다.
 * 규칙을 바꾸면 명세와 이 조각을 같이 고친다. "오늘"({@code :today})과 "지금"({@code :now})은 DB의 시계가 아니라 서버 시계
 * ({@code Clock})에서 받는다 — 시험에서 시계를 고정해 마감 경계를 확인할 수 있게.
 */
public interface DepartureRepository extends JpaRepository<Departure, Long> {

    /** 고객에게 보이는 출발건({@code d}): 모객중·출발확정·예약마감이면서 출발일이 오늘 이후. 상품이 보이는지는 따로 본다. */
    String VISIBLE = " (d.status in (OPEN, GUARANTEED, CLOSED) and d.departureDate >= :today) ";

    /**
     * 보이는 출발건 중 예약할 수 있는 것: 모객중·출발확정이고, 남은 자리가 있고(최대 인원이 비면 제한 없음), 마감 전이다.
     * 마감일시가 비면 출발일 전날까지(한국 날짜) [가정] — 출발일이 오늘보다 뒤면 된다.
     */
    String BOOKABLE = " (" + VISIBLE + " and d.status in (OPEN, GUARANTEED)"
            + " and (d.maxPax is null or d.maxPax - d.reservedPax >= 1)"
            + " and (d.bookingDeadline > :now or (d.bookingDeadline is null and d.departureDate > :today))) ";

    /** 출발일 범위를 끝없이 둘 때의 끝 날짜 */
    LocalDate NO_END = LocalDate.of(9999, 12, 31);

    /**
     * 좌석을 바꾸려고 출발건 한 줄을 잠가 읽는다({@code SELECT … FOR UPDATE}, 이슈 #14).
     * 같은 출발건을 잠그려는 다른 트랜잭션은 이 트랜잭션이 끝날 때까지 기다린다. 트랜잭션 안에서만 부른다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Departure d where d.id = :id")
    Optional<Departure> findByIdForUpdate(@Param("id") long id);

    /** 일괄 등록(A-22) 하나로 만든 출발건을 줄 순서대로 읽는다. 없으면 빈 목록. */
    List<Departure> findByBulkRequestIdOrderByBulkSeqAsc(UUID bulkRequestId);

    /**
     * 상품마다 예약할 수 있는 출발건의 요약(성인 최저가·가장 이른 출발일·출발확정 수). 그런 출발건이 없는 상품은 결과에 없다.
     * {@code from}~{@code to}(출발일)과 {@code statuses}(출발건 상태)로 더 좁힐 수 있다.
     * 상품마다 따로 읽지 않고 한 번에 묶어(group by) 읽는다 — 상품 수만큼 쿼리가 나가지 않게(N+1).
     */
    @Query("""
            select new com.ieumtour.product.dto.BookableSummary(
                d.product.id, min(price.price), min(d.departureDate),
                sum(case when d.status = GUARANTEED then 1 else 0 end))
            from DeparturePrice price join price.departure d
            where price.ageType = ADULT
              and d.product.id in :productIds
              and d.departureDate between :from and :to
              and (cast(:returnDate as date) is null or d.returnDate = :returnDate)
              and d.status in :statuses
              and""" + BOOKABLE + """
            group by d.product.id
            """)
    List<BookableSummary> findBookableSummaries(
            @Param("productIds") Collection<Long> productIds,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("returnDate") LocalDate returnDate,
            @Param("statuses") Collection<DepartureStatus> statuses,
            @Param("today") LocalDate today,
            @Param("now") Instant now);

    /** {@link #findBookableSummaries}를 상품 번호로 꺼내기 쉽게 바꾼다. 상품이 없으면 쿼리를 부르지 않는다. */
    default Map<Long, BookableSummary> findBookableSummaryMap(
            Collection<Long> productIds,
            LocalDate from,
            LocalDate to,
            Collection<DepartureStatus> statuses,
            LocalDate today,
            Instant now) {
        return findBookableSummaryMap(productIds, from, to, statuses, today, now, null);
    }

    default Map<Long, BookableSummary> findBookableSummaryMap(
            Collection<Long> productIds,
            LocalDate from,
            LocalDate to,
            Collection<DepartureStatus> statuses,
            LocalDate today,
            Instant now,
            LocalDate returnDate) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return findBookableSummaries(productIds, from, to, returnDate, statuses, today, now).stream()
                .collect(Collectors.toMap(BookableSummary::productId, summary -> summary));
    }

    /** 출발일·상태로 좁히지 않은 요약(오늘부터 끝까지, 모객중·출발확정). 관리자 목록·고객 상세가 쓴다. */
    default Map<Long, BookableSummary> findBookableSummaryMap(Collection<Long> productIds, LocalDate today, Instant now) {
        return findBookableSummaryMap(
                productIds, today, NO_END, List.of(DepartureStatus.OPEN, DepartureStatus.GUARANTEED), today, now);
    }

    /** 메인에서 상품마다 첫 출발을 고르도록 예약 가능한 출발건과 성인가를 이른 순으로 읽는다. */
    @Query("""
            select price from DeparturePrice price join fetch price.departure d join d.product p
            where p.status = ON_SALE and p.visible = true and price.ageType = ADULT
              and d.departureDate <= :lastDay
              and""" + BOOKABLE + """
            order by d.departureDate, d.startTime nulls first, d.id
            """)
    List<DeparturePrice> findUpcomingPrices(
            @Param("today") LocalDate today, @Param("lastDay") LocalDate lastDay, @Param("now") Instant now);

    /** 한 상품의 출발일 범위 안 보이는 출발건. 출발일 → 시작 시각(없는 것 먼저) → 번호 순. */
    @Query("""
            select d from Departure d
            where d.product.id = :productId
              and d.departureDate between :from and :to
              and""" + VISIBLE + """
            order by d.departureDate, d.startTime nulls first, d.id
            """)
    List<Departure> findVisible(
            @Param("productId") long productId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("today") LocalDate today);

    /** 보이는 출발건 하나와 그 상품(C-10). 상품도 판매중·노출이어야 한다. 상품을 같은 쿼리로 함께 읽는다. */
    @Query("""
            select d from Departure d join fetch d.product p
            where d.id = :id
              and p.status = ON_SALE and p.visible = true
              and""" + VISIBLE)
    Optional<Departure> findVisibleWithProduct(@Param("id") long id, @Param("today") LocalDate today);

    /** 한 상품의 출발일 범위 안 출발건을 상태와 상관없이 모두(A-20). 출발일 → 시작 시각(없는 것 먼저) → 번호 순. */
    @Query("""
            select d from Departure d
            where d.product.id = :productId
              and d.departureDate between :from and :to
            order by d.departureDate, d.startTime nulls first, d.id
            """)
    List<Departure> findAllInRange(
            @Param("productId") long productId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** 주어진 출발건 중 예약할 수 있는 것의 번호. */
    @Query("select d.id from Departure d where d.id in :ids and" + BOOKABLE)
    List<Long> findBookableIds(
            @Param("ids") Collection<Long> ids, @Param("today") LocalDate today, @Param("now") Instant now);

    /** 한 상품의 예약할 수 있는 출발일, 이른 순. */
    @Query("""
            select distinct d.departureDate from Departure d
            where d.product.id = :productId
              and""" + BOOKABLE + """
            order by d.departureDate
            """)
    List<LocalDate> findBookableDates(
            @Param("productId") long productId, @Param("today") LocalDate today, @Param("now") Instant now);
}
