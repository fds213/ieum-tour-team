package com.ieumtour.product.repository;

import com.ieumtour.product.entity.ProductDraft;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** 관리자 상품 임시저장 조회. */
public interface ProductDraftRepository extends JpaRepository<ProductDraft, Long> {

    /** 등록 전 임시저장 한 쪽과 카테고리 경로를 최근 저장 순서로 읽는다. */
    @EntityGraph(attributePaths = {"category", "category.parent"})
    Page<ProductDraft> findByProductIdIsNullOrderByUpdatedAtDescIdDesc(Pageable pageable);
}
