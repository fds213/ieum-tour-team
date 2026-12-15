package com.ieumtour.product.repository;

import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 상품 조회. {@link JpaRepository}가 기본 메서드(findById, findAll, save …)를 만들어 주고,
 * {@link JpaSpecificationExecutor}는 검색 조건({@link ProductSpecs})으로 찾는 메서드를 더한다.
 */
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    /** 판매상태를 확인하고 바꾸거나 편집을 마칠 때까지 같은 상품의 상태 변경을 기다리게 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") long id);

    /** 상태·노출이 맞는 상품 하나. 고객에게 보이는 상품: {@code (id, ON_SALE)}. */
    Optional<Product> findByIdAndStatusAndVisibleTrue(Long id, ProductStatus status);

    /** 상태·노출이 맞는 상품이 있는지. */
    boolean existsByIdAndStatusAndVisibleTrue(Long id, ProductStatus status);

    /** 사진을 바꾸는 동안 같은 상품에 대한 변경은 기다린다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findForImageUpdate(@Param("id") long id);

    /** 이 카테고리에 달린 상품이 판매상태·노출과 상관없이 하나라도 있는지(A-16 삭제). */
    boolean existsByCategoryId(Long categoryId);

    /**
     * 상품의 수정자·수정 시각만 바꾼다(A-14 일정 저장). 상품을 잠그고 보관 여부를 확인한 뒤 호출한다.
     * 엔티티로 고치면 수정자가 같을 때 바뀐 칸이 없어
     * 수정 시각({@code @UpdateTimestamp})도 그대로이므로 두 칸을 직접 쓴다.
     */
    @Modifying
    @Query("update Product product set product.updatedBy = :adminId, product.updatedAt = :now where product.id = :id")
    int markUpdated(@Param("id") long id, @Param("adminId") long adminId, @Param("now") Instant now);

    /**
     * 검색 조건에 맞는 상품 한 쪽. 관리자 목록은 카테고리 경로(상위 › 하위)를 보여 주므로 카테고리와 그 상위를 같은 쿼리로
     * 함께 읽는다 — 따로 읽으면 상품 수만큼 쿼리가 더 나간다(N+1).
     */
    @Override
    @EntityGraph(attributePaths = {"category", "category.parent"})
    Page<Product> findAll(Specification<Product> spec, Pageable pageable);
}
