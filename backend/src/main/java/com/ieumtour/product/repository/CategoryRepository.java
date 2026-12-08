package com.ieumtour.product.repository;

import com.ieumtour.product.entity.Category;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 카테고리 조회와 A-16 관리. */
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

    /** 최상위 카테고리들. 노출순서 → 번호 순. */
    List<Category> findByParentIsNullOrderByDisplayOrderAscIdAsc();

    /** 한 상위 카테고리의 하위들. 노출순서 → 번호 순. 없는 상위면 빈 목록. */
    List<Category> findByParentIdOrderByDisplayOrderAscIdAsc(Long parentId);

    /** 하위 카테고리가 하나라도 있는지. */
    boolean existsByParentId(Long parentId);

    /**
     * 카테고리 몇 개를 잠그고 읽는다(A-16 등록·수정). 두 관리자가 동시에 고쳐 3단계가 되는 것을 막는다 — 예를 들어 한 사람이
     * 최상위 A를 B 아래로 옮기는 사이 다른 사람이 A 아래에 하위를 만드는 경우. 번호 순으로 잠가 서로 기다리다 멈추지 않게 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.id in :ids order by c.id")
    List<Category> findAllByIdForUpdate(@Param("ids") Collection<Long> ids);

    /**
     * 한 상위 카테고리와 그 하위들을 번호 순으로 잠그고 읽는다(A-16 순서 바꾸기). 엔티티는 고친 칸만이 아니라 행 전체를 다시 쓰므로,
     * 잠그지 않고 읽으면 그사이 다른 관리자가 옮긴 하위의 상위를 옛 값으로 되돌린다. 잠그면 그 수정이 끝난 뒤의 값을 읽는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.id = :parentId or c.parent.id = :parentId order by c.id")
    List<Category> findWithChildrenForUpdate(@Param("parentId") long parentId);

    /** 최상위 카테고리들을 번호 순으로 잠그고 읽는다(A-16 최상위끼리 순서 바꾸기). 잠그는 이유는 위와 같다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.parent is null order by c.id")
    List<Category> findTopLevelForUpdate();
}
