package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductItinerary;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 일차별 일정 조회. */
public interface ProductItineraryRepository extends JpaRepository<ProductItinerary, Long> {

    /** 한 상품의 일정, 일차 순. 메서드 이름이 곧 쿼리다: {@code where product.id = ? order by dayNo}. */
    List<ProductItinerary> findByProductIdOrderByDayNo(Long productId);

    /**
     * 한 상품의 일정을 모두 지운다(A-14 저장 — 통째로 바꾸기). 부르는 즉시 DELETE가 나간다. 엔티티를 하나씩 지우면 Hibernate가 새 일차의
     * INSERT를 DELETE보다 먼저 보내 {@code (product_id, day_no)} 유일 제약에 걸린다.
     */
    @Modifying
    @Query("delete from ProductItinerary itinerary where itinerary.product.id = :productId")
    void deleteAllOfProduct(@Param("productId") long productId);
}
