package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductOption;
import com.ieumtour.product.entity.ProductOptionType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 상품별 추가 요금 조회. 상품과 유형의 조합은 한 행이다. */
public interface ProductOptionRepository extends JpaRepository<ProductOption, Long> {

    /** 관리자는 숨긴 옵션도 읽고 수정할 수 있다. */
    Optional<ProductOption> findByProductIdAndOptionType(long productId, ProductOptionType optionType);

    /** 고객이 선택할 수 있는 공개 옵션을 읽는다. 상품 공개 여부는 호출한 쪽에서 검사한다. */
    Optional<ProductOption> findByProductIdAndOptionTypeAndVisibleTrue(long productId, ProductOptionType optionType);
}
