package com.ieumtour.product.repository;

import com.ieumtour.product.entity.DeparturePrice;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** 출발건 가격 조회. */
public interface DeparturePriceRepository extends JpaRepository<DeparturePrice, Long> {

    /**
     * 여러 출발건의 가격을 한 번에 읽는다(출발건마다 따로 읽지 않는다 — N+1).
     * 메서드 이름이 곧 쿼리다: {@code departure.id in (…)}. Legacy MyBatis라면 매퍼 XML에 쓰던 select 하나다.
     */
    List<DeparturePrice> findByDepartureIdIn(Collection<Long> departureIds);
}
