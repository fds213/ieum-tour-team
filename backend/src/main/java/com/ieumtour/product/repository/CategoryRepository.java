package com.ieumtour.product.repository;

import com.ieumtour.product.entity.Category;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 카테고리 조회. */
public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** 이 카테고리와 그 하위 카테고리의 번호. 없는 번호면 빈 목록. */
    @Query("select c.id from Category c where c.id = :id or c.parent.id = :id")
    List<Long> findIdsWithChildren(@Param("id") long id);

    /**
     * 고객에게 보이는 카테고리. 상위가 숨김이면 하위도 뺀다. 같은 단계는 노출순서 → 번호 순.
     * {@code left join fetch}로 상위 카테고리를 같은 쿼리에서 함께 읽는다.
     */
    @Query("""
            select c from Category c left join fetch c.parent p
            where c.visible = true and (p is null or p.visible = true)
            order by c.displayOrder, c.id
            """)
    List<Category> findVisible();
}
