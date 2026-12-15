package com.ieumtour.content.repository;

import com.ieumtour.content.dto.FaqResponse;
import com.ieumtour.content.entity.Faq;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface FaqRepository extends Repository<Faq, Long> {

    /** 공개 질문만 표시 순서대로 읽고, 순서가 같으면 등록 번호로 정렬한다. */
    List<FaqResponse> findByVisibleTrueOrderByDisplayOrderAscIdAsc();

    /** 관리자용으로 숨긴 질문까지 같은 순서로 읽는다. */
    List<Faq> findAllByOrderByDisplayOrderAscIdAsc();

    /** 읽기는 허용하고 FAQ 쓰기만 직렬화한다. 빈 표의 첫 등록도 잠근다. */
    @Modifying
    @Query(value = "lock table faq in share row exclusive mode", nativeQuery = true)
    void lockForUpdate();

    /** 잠금 뒤 전체 표시 순서의 현재 최댓값을 읽는다. */
    @Query("select coalesce(max(f.displayOrder), 0) from Faq f")
    int maxDisplayOrder();

    /** 수정 대상 FAQ를 읽는다. */
    Optional<Faq> findById(long id);

    /** 새 FAQ를 저장한다. */
    Faq save(Faq faq);

    /** 수정을 확인한 FAQ 한 건을 삭제한다. */
    void delete(Faq faq);
}
