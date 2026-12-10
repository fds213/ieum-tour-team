package com.ieumtour.content.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.content.dto.NoticeDetail;
import com.ieumtour.content.dto.NoticeListItem;
import com.ieumtour.content.entity.Notice;
import com.ieumtour.content.repository.NoticeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공개 공지 목록과 상세를 조회한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NoticeService {

    private final NoticeRepository repository;

    public Page<NoticeListItem> getNotices(Pageable pageable) {
        // 쿼리가 상단고정·등록 시각·ID 순으로 정렬한다. 요청에서는 페이지 번호와 크기만 사용한다.
        PageRequest page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        if (page.getOffset() > Integer.MAX_VALUE) {
            return new PageImpl<>(List.of(), page, repository.countByVisibleTrue());
        }
        return repository.findPublicNotices(page);
    }

    public NoticeDetail getNotice(long id) {
        Notice notice = repository.findByIdAndVisibleTrue(id)
                .orElseThrow(() -> new BusinessException(ContentErrorCode.NOTICE_NOT_FOUND));
        return new NoticeDetail(
                notice.getId(), notice.getTitle(), notice.isPinned(), KoreaTime.toApi(notice.getCreatedAt()),
                notice.getContentHtml());
    }
}
