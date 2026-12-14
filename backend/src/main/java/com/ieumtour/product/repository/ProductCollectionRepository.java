package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductCollection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** 고객에게 보이는 상품 묶음을 조회한다. */
public interface ProductCollectionRepository extends JpaRepository<ProductCollection, Long> {

    /** 노출한 묶음을 표시 순서와 번호 순으로 읽는다. */
    List<ProductCollection> findByVisibleTrueOrderByDisplayOrderAscIdAsc();
}
