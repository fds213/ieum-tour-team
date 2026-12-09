package com.ieumtour.product.repository;

import com.ieumtour.product.entity.DeparturePrice;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 출발건 가격 조회. */
public interface DeparturePriceRepository extends JpaRepository<DeparturePrice, Long> {

    /**
     * 여러 출발건의 가격을 한 번에 읽는다(출발건마다 따로 읽지 않는다 — N+1).
     * 메서드 이름이 곧 쿼리다: {@code departure.id in (…)}. Legacy MyBatis라면 매퍼 XML에 쓰던 select 하나다.
     */
    List<DeparturePrice> findByDepartureIdIn(Collection<Long> departureIds);

    /**
     * 한 출발건의 가격 줄을 모두 지운다(A-21 수정 — 가격은 통째로 바꾼다). 부르는 즉시 DELETE가 나간다.
     * 엔티티를 하나씩 지우면 Hibernate가 새 줄 INSERT를 먼저 보내 (departure_id, age_type) 유일 제약에 걸린다.
     */
    @Modifying
    @Query("delete from DeparturePrice price where price.departure.id = :departureId")
    void deleteAllOfDeparture(@Param("departureId") long departureId);
}
