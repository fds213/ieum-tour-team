package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductImage;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 상품 이미지 조회. */
public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    /** 상품 상세의 이미지: 대표(THUMBNAIL) 먼저, 그다음 상세(GALLERY). 각각 노출순서대로. */
    @Query("""
            select i from ProductImage i
            where i.product.id = :productId
            order by case when i.imageType = THUMBNAIL then 0 else 1 end, i.displayOrder, i.id
            """)
    List<ProductImage> findForDetail(@Param("productId") long productId);

    /** 여러 상품의 대표 이미지. 노출순서대로 — 상품마다 처음 나오는 것이 목록의 그림이다. */
    @Query("""
            select i from ProductImage i
            where i.product.id in :productIds and i.imageType = THUMBNAIL
            order by i.displayOrder, i.id
            """)
    List<ProductImage> findThumbnails(@Param("productIds") Collection<Long> productIds);
}
