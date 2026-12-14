package com.ieumtour.content.repository;

import com.ieumtour.content.dto.FaqResponse;
import com.ieumtour.content.entity.Faq;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface FaqRepository extends Repository<Faq, Long> {

    /** 공개 질문만 표시 순서대로 읽고, 순서가 같으면 등록 번호로 정렬한다. */
    List<FaqResponse> findByVisibleTrueOrderByDisplayOrderAscIdAsc();
}
