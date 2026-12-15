package com.ieumtour.content.service;

import static java.time.temporal.ChronoUnit.SECONDS;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.HtmlSanitizer;
import com.ieumtour.content.dto.AdminFaq;
import com.ieumtour.content.dto.AdminFaqSaveRequest;
import com.ieumtour.content.dto.AdminFaqUpdateRequest;
import com.ieumtour.content.entity.Faq;
import com.ieumtour.content.repository.FaqRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 FAQ 목록과 저장 규칙(A-41). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminFaqService {

    private final FaqRepository repository;
    private final Clock clock;

    /** 관리자에게는 공개·숨김 여부와 편집에 필요한 수정 시각도 내려준다. */
    public List<AdminFaq> list() {
        return repository.findAllByOrderByDisplayOrderAscIdAsc().stream().map(AdminFaq::from).toList();
    }

    /** 쓰기 잠금을 얻은 뒤 전체 목록의 맨 뒤에 새 FAQ를 추가한다. */
    @Transactional
    public AdminFaq create(AdminFaqSaveRequest request, long adminId) {
        String answer = cleanAnswer(request.answerHtml());
        repository.lockForUpdate();
        Faq faq = Faq.create(request.category(), request.question(), answer, request.visible(),
                nextDisplayOrder(), adminId, clock.instant().truncatedTo(SECONDS));
        return AdminFaq.from(repository.save(faq));
    }

    /** 잠금 뒤 수정 시각을 대조하고, 분류가 바뀐 질문은 맨 뒤로 옮긴다. */
    @Transactional
    public AdminFaq update(long id, AdminFaqUpdateRequest request, long adminId) {
        AdminFaqSaveRequest values = request.values();
        String answer = cleanAnswer(values.answerHtml());
        repository.lockForUpdate();
        Faq faq = repository.findById(id).orElseThrow(() -> new BusinessException(ContentErrorCode.FAQ_NOT_FOUND));
        Instant before = faq.getUpdatedAt().truncatedTo(SECONDS);
        if (!before.equals(request.updatedAt())) {
            throw new BusinessException(ContentErrorCode.FAQ_CHANGED);
        }
        int order = faq.getCategory().equals(values.category()) ? faq.getDisplayOrder() : nextDisplayOrder();
        Instant now = clock.instant().truncatedTo(SECONDS);
        Instant next = now.isAfter(before) ? now : before.plusSeconds(1);
        faq.update(values.category(), values.question(), answer, values.visible(), order, adminId, next);
        return AdminFaq.from(faq);
    }

    /** 쓰기 잠금이 잡힌 상태에서 숨김 항목을 포함한 최대 순서의 다음 번호를 계산한다. */
    private int nextDisplayOrder() {
        return Math.incrementExact(repository.maxDisplayOrder());
    }

    /** 허용한 HTML을 남기고 표시할 글자가 없는 답을 거절한다. */
    private static String cleanAnswer(String html) {
        String answer = HtmlSanitizer.sanitize(html).strip();
        boolean hasText = Jsoup.parseBodyFragment(answer).text().codePoints()
                .anyMatch(code -> !Character.isWhitespace(code) && !Character.isSpaceChar(code) && code != 0xFEFF);
        if (!hasText) {
            throw BusinessException.invalidField("answerHtml", "답을 입력해 주세요.");
        }
        return answer;
    }
}
