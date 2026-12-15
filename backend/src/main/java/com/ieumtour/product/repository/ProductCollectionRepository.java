package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductCollection;
import com.ieumtour.product.entity.ProductCollectionItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** 고객에게 보이는 상품 묶음을 조회한다. */
public interface ProductCollectionRepository extends JpaRepository<ProductCollection, Long> {

    /** 노출한 묶음을 표시 순서와 번호 순으로 읽는다. */
    List<ProductCollection> findByVisibleTrueOrderByDisplayOrderAscIdAsc();

    /** 메인의 노출 묶음과 공개 상품 연결을 순서대로 읽는다. 상품 본문은 가져오지 않는다. */
    @Query("""
            select i from ProductCollectionItem i
            join fetch i.collection c join i.product p
            where c.visible = true and p.visible = true and p.status = ON_SALE
            order by c.displayOrder, c.id, i.displayOrder, i.id
            """)
    List<ProductCollectionItem> findMainItems();
}
