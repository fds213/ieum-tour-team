package com.ieumtour.product.repository;

import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 상품 조회. {@link JpaRepository}가 기본 메서드(findById, findAll, save …)를 만들어 주고,
 * {@link JpaSpecificationExecutor}는 검색 조건({@link ProductSpecs})으로 찾는 메서드를 더한다.
 */
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    /** 상태·노출이 맞는 상품 하나. 고객에게 보이는 상품: {@code (id, ON_SALE)}. */
    Optional<Product> findByIdAndStatusAndVisibleTrue(Long id, ProductStatus status);

    /** 상태·노출이 맞는 상품이 있는지. */
    boolean existsByIdAndStatusAndVisibleTrue(Long id, ProductStatus status);

    /** 이 카테고리에 달린 상품이 판매상태·노출과 상관없이 하나라도 있는지(A-16 삭제). */
    boolean existsByCategoryId(Long categoryId);

    /**
     * 검색 조건에 맞는 상품 한 쪽. 관리자 목록은 카테고리 경로(상위 › 하위)를 보여 주므로 카테고리와 그 상위를 같은 쿼리로
     * 함께 읽는다 — 따로 읽으면 상품 수만큼 쿼리가 더 나간다(N+1).
     */
    @Override
    @EntityGraph(attributePaths = {"category", "category.parent"})
    Page<Product> findAll(Specification<Product> spec, Pageable pageable);
}
