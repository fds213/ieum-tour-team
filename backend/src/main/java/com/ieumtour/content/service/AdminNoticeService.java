package com.ieumtour.content.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.HtmlSanitizer;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.content.dto.AdminNoticeDetail;
import com.ieumtour.content.dto.AdminNoticeListItem;
import com.ieumtour.content.dto.AdminNoticeSaveRequest;
import com.ieumtour.content.entity.Notice;
import com.ieumtour.content.repository.NoticeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자가 공개·숨김 공지를 조회하고 등록·수정할 수 있게 한다. */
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
        return detail(findNotice(id));
    }

    /** 새 공지를 등록하고 저장된 상세를 반환한다. */
    @Transactional
    public AdminNoticeDetail create(AdminNoticeSaveRequest request, long adminId) {
        Notice notice = Notice.create(request.title(), cleanContent(request.contentHtml()), request.pinned(),
                request.visible(), adminId);
        return detail(repository.save(notice));
    }

    /** 기존 공지의 등록 정보는 보존하고 편집값과 수정자를 갱신한다. */
    @Transactional
    public AdminNoticeDetail update(long id, AdminNoticeSaveRequest request, long adminId) {
        Notice notice = findNotice(id);
        notice.update(request.title(), cleanContent(request.contentHtml()), request.pinned(), request.visible(), adminId);
        return detail(notice);
    }

    /** 공지를 찾지 못하면 관리자 공지 조회와 저장에 같은 오류를 반환한다. */
    private Notice findNotice(long id) {
        return repository.findById(id)
                .orElseThrow(() -> new BusinessException(ContentErrorCode.NOTICE_NOT_FOUND));
    }

    /** 허용된 HTML만 남기고 표시할 글자가 없으면 본문 입력 오류를 반환한다. */
    private static String cleanContent(String html) {
        String clean = HtmlSanitizer.sanitize(html);
        if (Jsoup.parseBodyFragment(clean).text().isBlank()) {
            throw BusinessException.invalidField("contentHtml", "공지 본문을 입력해 주세요.");
        }
        return clean;
    }

    /** 조회와 저장에 공통으로 쓰는 관리자 상세 응답을 만든다. */
    private static AdminNoticeDetail detail(Notice notice) {
        return new AdminNoticeDetail(notice.getId(), notice.getTitle(), notice.isPinned(), notice.isVisible(),
                KoreaTime.toApi(notice.getCreatedAt()), notice.getContentHtml());
    }
}
