package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductDraft;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 관리자 상품 임시저장 조회. */
public interface ProductDraftRepository extends JpaRepository<ProductDraft, Long> {

    /** 등록 전 임시저장 한 쪽과 카테고리 경로를 최근 저장 순서로 읽는다. */
    @EntityGraph(attributePaths = {"category", "category.parent"})
    Page<ProductDraft> findByProductIdIsNullOrderByUpdatedAtDescIdDesc(Pageable pageable);

    /** 등록·덮어쓰기·버리기에서 공통으로 임시저장 행을 잠가 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from ProductDraft d where d.id = :id")
    Optional<ProductDraft> findByIdForUpdate(@Param("id") long id);
}
