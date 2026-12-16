package com.ieumtour.content.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.content.dto.TermResponse;
import com.ieumtour.content.entity.Term;
import com.ieumtour.content.entity.TermAgreement;
import com.ieumtour.content.entity.TermType;
import com.ieumtour.content.entity.TermType.AppliesTo;
import com.ieumtour.content.repository.TermAgreementRepository;
import com.ieumtour.content.repository.TermRepository;
import com.ieumtour.product.entity.RegionType;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TermService {

    private static final Set<TermType> REQUIRED_SIGNUP_TERMS = Set.of(TermType.SERVICE, TermType.SIGNUP_PRIVACY_CONSENT);

    private final TermRepository termRepository;
    private final TermAgreementRepository termAgreementRepository;
    private final Clock clock;

    /** 서버 시각에 시행 중인 최신 판을 종류별로 골라 명세 순서로 돌려준다. */
    @Transactional(readOnly = true)
    public List<TermResponse> getCurrentTerms() {
        return termRepository.findCurrentTerms(clock.instant()).stream()
                .sorted(Comparator.comparing(Term::getTermsType))
                .map(TermResponse::from)
                .toList();
    }

    /** 예약에 필요한 최신 약관 동의를 검사하고 같은 트랜잭션에 기록한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAgreements(long reservationId, RegionType regionType, List<Long> agreedTermIds) {
        Instant agreedAt = clock.instant();
        AppliesTo region = switch (regionType) {
            case DOMESTIC -> AppliesTo.DOMESTIC;
            case OVERSEAS -> AppliesTo.OVERSEAS;
        };
        Predicate<TermType> appliesAtBooking = type -> type.isAgreeAtBooking()
                && (type.getAppliesTo() == AppliesTo.ALL || type.getAppliesTo() == region);

        Set<Long> validatedIds = validateAgreements(agreedAt, agreedTermIds, appliesAtBooking, TermType::isRequired,
                "현재 예약에 적용되는 최신 약관을 확인해 주세요.");
        termAgreementRepository.saveAll(validatedIds.stream()
                .map(termsId -> new TermAgreement(reservationId, termsId, agreedAt))
                .toList());
    }

    /** 가입 약관을 검사하고 회원을 만드는 트랜잭션에 동의 기록을 남긴다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSignupAgreements(long memberId, List<Long> agreedTermIds) {
        Instant agreedAt = clock.instant();
        Predicate<TermType> appliesAtSignup = type -> REQUIRED_SIGNUP_TERMS.contains(type) || type == TermType.MARKETING;
        Set<Long> validatedIds = validateAgreements(agreedAt, agreedTermIds, appliesAtSignup, REQUIRED_SIGNUP_TERMS::contains,
                "현재 회원가입에 적용되는 최신 약관을 확인해 주세요.");
        termAgreementRepository.saveAll(validatedIds.stream()
                .map(termsId -> TermAgreement.forSignup(memberId, termsId, agreedAt))
                .toList());
    }

    private Set<Long> validateAgreements(Instant agreedAt, List<Long> agreedTermIds, Predicate<TermType> applies,
            Predicate<TermType> required, String invalidTermMessage) {
        if (agreedTermIds == null || agreedTermIds.isEmpty()) {
            throw BusinessException.invalidField("agreedTermIds", "필수 약관에 모두 동의해 주세요.");
        }

        Map<Long, TermType> currentTerms = termRepository.findCurrentTerms(agreedAt).stream()
                .filter(term -> applies.test(term.getTermsType()))
                .collect(Collectors.toMap(Term::getId, Term::getTermsType));
        Set<Long> uniqueIds = new LinkedHashSet<>(agreedTermIds);
        Set<TermType> agreedTypes = EnumSet.noneOf(TermType.class);
        for (Long id : uniqueIds) {
            TermType type = id == null ? null : currentTerms.get(id);
            if (type == null) {
                throw BusinessException.invalidField("agreedTermIds", invalidTermMessage);
            }
            agreedTypes.add(type);
        }

        boolean missingRequired = Arrays.stream(TermType.values())
                .filter(applies)
                .filter(required)
                .anyMatch(type -> !agreedTypes.contains(type));
        if (missingRequired) {
            throw BusinessException.invalidField("agreedTermIds", "필수 약관에 모두 동의해 주세요.");
        }

        return uniqueIds;
    }
}
