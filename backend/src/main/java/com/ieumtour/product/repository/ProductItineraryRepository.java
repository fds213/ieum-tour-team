package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductItinerary;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** 일차별 일정 조회. */
public interface ProductItineraryRepository extends JpaRepository<ProductItinerary, Long> {

    /** 한 상품의 일정, 일차 순. 메서드 이름이 곧 쿼리다: {@code where product.id = ? order by dayNo}. */
    List<ProductItinerary> findByProductIdOrderByDayNo(Long productId);
}
