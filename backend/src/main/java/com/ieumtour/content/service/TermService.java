package com.ieumtour.content.service;

import com.ieumtour.content.dto.TermResponse;
import com.ieumtour.content.entity.Term;
import com.ieumtour.content.repository.TermRepository;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TermService {

    private final TermRepository termRepository;
    private final Clock clock;

    /** 서버 시각에 시행 중인 최신 판을 종류별로 골라 명세 순서로 돌려준다. */
    @Transactional(readOnly = true)
    public List<TermResponse> getCurrentTerms() {
        return termRepository.findCurrentTerms(clock.instant()).stream()
                .sorted(Comparator.comparing(Term::getTermsType))
                .map(TermResponse::from)
                .toList();
    }
}
