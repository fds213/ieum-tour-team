package com.ieumtour.content.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.content.dto.AdminNoticeDetail;
import com.ieumtour.content.dto.AdminNoticeListItem;
import com.ieumtour.content.entity.Notice;
import com.ieumtour.content.repository.NoticeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 공개·숨김 공지를 모두 읽을 수 있게 한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminNoticeService {

    private final NoticeRepository repository;

    /** 공지 목록과 전체 공지 수를 반환한다. */
    public Page<AdminNoticeListItem> getNotices(int page, int size) {
        PageRequest pageable = PageRequest.of(page, size);
        if (pageable.getOffset() > Integer.MAX_VALUE) {
            return new PageImpl<>(List.of(), pageable, repository.count());
        }
        return repository.findAdminNotices(pageable);
    }

    /** ID로 공지를 읽고 저장된 본문과 노출 여부를 반환한다. */
    public AdminNoticeDetail getNotice(long id) {
        Notice notice = repository.findById(id)
                .orElseThrow(() -> new BusinessException(ContentErrorCode.NOTICE_NOT_FOUND));
        return new AdminNoticeDetail(notice.getId(), notice.getTitle(), notice.isPinned(), notice.isVisible(),
                KoreaTime.toApi(notice.getCreatedAt()), notice.getContentHtml());
    }
}
