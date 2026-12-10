package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminProductDraftListItem;
import com.ieumtour.product.dto.AdminProductDraftResponse;
import com.ieumtour.product.dto.AdminProductDraftSaveRequest;
import com.ieumtour.product.dto.AdminProductDraftSaveResponse;
import com.ieumtour.product.entity.Category;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductDraft;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import com.ieumtour.product.repository.CategoryRepository;
import com.ieumtour.product.repository.ProductDraftRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** A-11 관리자 상품 임시저장. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminProductDraftService {

    private static final Sort RECENT_FIRST = Sort.by(Sort.Direction.DESC, "updatedAt", "id");

    private final ProductDraftRepository draftRepository;
    private final CategoryRepository categoryRepository;
    private final EntityManager entityManager;
    private final Clock clock;

    /** 등록 전 임시저장만 고정된 최신 저장 순서로 읽는다. */
    public Page<AdminProductDraftListItem> list(Pageable pageable) {
        PageRequest sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), RECENT_FIRST);
        return draftRepository.findByProductIdIsNull(sorted).map(draft -> new AdminProductDraftListItem(
                draft.getId(), draft.getProductCode(), draft.getName(),
                draft.getCategory() == null ? null : draft.getCategory().path(),
                KoreaTime.toApi(draft.getUpdatedAt())));
    }

    /** 등록 여부와 상관없이 보관한 폼과 연결된 상품 번호를 읽는다. */
    public AdminProductDraftResponse get(long id) {
        ProductDraft draft = draftRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_DRAFT_NOT_FOUND));
        return new AdminProductDraftResponse(
                draft.getId(), draft.getProductCode(), draft.getName(), draft.getSummary(),
                draft.getCategory() == null ? null : draft.getCategory().getId(),
                draft.getProductType(), draft.getRegionType(), draft.getCountryRegion(),
                draft.getNights(), draft.getDays(), draft.getDefaultMinPax(), draft.getDefaultMaxPax(),
                draft.getDepositType(), draft.getDepositAmount(), draft.getDepositRate(),
                draft.getBalanceDueDays(), draft.getStatus(), draft.getVisible(), draft.getDisplayOrder(),
                draft.getProductId(), KoreaTime.toApi(draft.getUpdatedAt()));
    }

    /** 빈 폼도 새 임시저장으로 보관한다. */
    @Transactional
    public AdminProductDraftSaveResponse create(AdminProductDraftSaveRequest request, long adminId) {
        ProductDraft draft = draftRepository.save(ProductDraft.create(toBasicInfo(request), adminId, clock.instant()));
        return toSaveResponse(draft);
    }

    /** 등록 전 임시저장을 잠근 뒤 폼 전체를 덮어쓴다. */
    @Transactional
    public AdminProductDraftSaveResponse update(long id, AdminProductDraftSaveRequest request, long adminId) {
        ProductDraft draft = lockUnregistered(id);
        draft.overwrite(toBasicInfo(request), adminId, clock.instant());
        return toSaveResponse(draft);
    }

    /** 등록 전 임시저장만 잠가 지운다. */
    @Transactional
    public void delete(long id) {
        draftRepository.delete(lockUnregistered(id));
    }

    /** 현재 트랜잭션에서 행을 잠그고, 미리 읽었던 객체라도 등록 여부를 최신 값으로 검사한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public ProductDraft lockUnregistered(long id) {
        ProductDraft draft = draftRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_DRAFT_NOT_FOUND));
        entityManager.refresh(draft);
        if (draft.getProductId() != null) {
            throw new BusinessException(ProductErrorCode.PRODUCT_DRAFT_REGISTERED);
        }
        return draft;
    }

    /** 선택한 카테고리를 확인하고 검사된 기본정보를 보관할 값으로 바꾼다. */
    private ProductDraft.BasicInfo toBasicInfo(AdminProductDraftSaveRequest request) {
        Category category = request.categoryId() == null ? null : categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> BusinessException.invalidField("categoryId", "존재하지 않는 카테고리입니다."));
        return ProductDraft.BasicInfo.builder()
                .productCode(request.productCode())
                .category(category)
                .name(request.name())
                .summary(request.summary())
                .productType(code(ProductType.class, request.productType()))
                .regionType(code(RegionType.class, request.regionType()))
                .countryRegion(request.countryRegion())
                .nights(request.nights())
                .days(request.days())
                .defaultMinPax(request.defaultMinPax())
                .defaultMaxPax(request.defaultMaxPax())
                .depositType(code(DepositType.class, request.depositType()))
                .depositAmount(request.depositAmount())
                .depositRate(request.depositRate())
                .balanceDueDays(request.balanceDueDays())
                .status(code(ProductStatus.class, request.status()))
                .visible(request.visible())
                .displayOrder(request.displayOrder())
                .build();
    }

    /** 검사를 통과한 문자열을 상품 코드 값으로 변환하고 빈 값은 보존한다. */
    private static <T extends Enum<T>> T code(Class<T> type, String value) {
        return value == null ? null : Enum.valueOf(type, value);
    }

    /** 저장 응답에 임시저장 번호와 한국 시각을 담는다. */
    private static AdminProductDraftSaveResponse toSaveResponse(ProductDraft draft) {
        return new AdminProductDraftSaveResponse(draft.getId(), KoreaTime.toApi(draft.getUpdatedAt()));
    }
}
