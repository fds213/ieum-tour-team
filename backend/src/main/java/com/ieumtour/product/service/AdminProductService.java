package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.util.HtmlSanitizer;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminProductEditResponse;
import com.ieumtour.product.dto.AdminProductListItem;
import com.ieumtour.product.dto.AdminProductSearchCondition;
import com.ieumtour.product.dto.AdminProductSaveResponse;
import com.ieumtour.product.dto.AdminProductStatusRequest;
import com.ieumtour.product.dto.BookableSummary;
import com.ieumtour.product.dto.ProductBasicInfoRequest;
import com.ieumtour.product.dto.ProductDetailUpdateRequest;
import com.ieumtour.product.entity.Category;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductDraft;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.repository.CategoryRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.ProductRepository;
import com.ieumtour.product.repository.ProductSpecs;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/** 관리자 화면의 상품 기본정보·상세내용 저장과 상품 조회 (docs/api/product.md 3장). 카테고리는 {@link AdminCategoryService}. */
@Service
@RequiredArgsConstructor
@Validated
@Transactional(readOnly = true)
public class AdminProductService {

    /** 정렬할 수 있는 칸(응답의 칸 이름 = 엔티티의 필드 이름). 명세에 없는 칸은 400. */
    private static final Set<String> SORTABLE = Set.of("displayOrder", "productCode", "name", "updatedAt");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final DepartureRepository departureRepository;
    private final AdminProductDraftService draftService;
    private final Clock clock;

    /**
     * 상품 목록 (A-10). 상품은 검색 조건(Specification)으로 DB에서 한 쪽만 읽고, 최저가·다음 출발일은 그 쪽의 상품 번호로
     * 한 번에 읽어 붙인다 — 상품마다 따로 읽지 않는다.
     */
    public Page<AdminProductListItem> getProducts(AdminProductSearchCondition condition, Pageable pageable) {
        String q = condition.q() == null ? null : condition.q().strip();
        List<Long> categoryIds =
                condition.categoryId() == null ? null : categoryRepository.findIdsWithChildren(condition.categoryId());
        Page<Product> page = productRepository.findAll(
                ProductSpecs.adminSearch(q, categoryIds, condition.status(), condition.visible()),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sortOf(pageable)));

        Map<Long, BookableSummary> summaries = departureRepository.findBookableSummaryMap(
                page.getContent().stream().map(Product::getId).toList(), LocalDate.now(clock), Instant.now(clock));
        return page.map(product -> toListItem(product, summaries.get(product.getId())));
    }

    /** 판매상태·노출에 관계없이 상품을 찾아 A-11·A-12의 기존 입력값을 돌려준다. */
    public AdminProductEditResponse getProductForEdit(long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND, "상품이 없습니다."));
        return new AdminProductEditResponse(
                product.getId(),
                product.getProductCode(),
                product.getName(),
                product.getSummary(),
                product.getCategory().getId(),
                product.getProductType(),
                product.getRegionType(),
                product.getCountryRegion(),
                product.getNights(),
                product.getDays(),
                product.getDefaultMinPax(),
                product.getDefaultMaxPax(),
                product.getDepositType(),
                product.getDepositAmount(),
                product.getDepositRate(),
                product.getBalanceDueDays(),
                product.getStatus(),
                product.isVisible(),
                product.getDisplayOrder(),
                product.getHighlightsHtml(),
                product.getDetailHtml(),
                product.getIncludedHtml(),
                product.getExcludedHtml(),
                product.getNoticeHtml(),
                product.getCancelPolicyHtml());
    }

    /** 요청의 기본정보로 상품을 등록하고, 임시저장이 있으면 같은 트랜잭션에서 연결한다. */
    @Transactional
    public AdminProductSaveResponse create(@Valid @NotNull ProductBasicInfoRequest request, @NotNull @Positive Long adminId) {
        Long draftId = request.draftId();
        if (draftId != null && draftId <= 0) {
            throw BusinessException.invalidField("draftId", "임시저장 번호는 1 이상이어야 합니다.");
        }
        ProductDraft draft = draftId == null ? null : draftService.lockUnregistered(draftId);
        validateBasicInfo(request);
        if (request.status() != ProductStatus.DRAFT && request.status() != ProductStatus.ON_SALE) {
            throw BusinessException.invalidField("status", "등록 시 준비중 또는 판매중을 선택해 주세요.");
        }

        int displayOrder = request.displayOrder() == null ? 0 : request.displayOrder();
        AdminProductSaveResponse saved = saveBasicInfo(
                Product.register(toBasicInfo(request, displayOrder), request.status(), adminId));
        if (draft != null) {
            draft.linkProduct(saved.id());
        }
        return saved;
    }

    /** 화면에서 본 판매상태와 잠가 읽은 상태가 같을 때만 허용한 방향으로 바꾼다. */
    @Transactional
    public void changeStatus(
            @Positive long id, @Valid @NotNull AdminProductStatusRequest request, @Positive long adminId) {
        Product product = lockProduct(id);
        if (product.getStatus() != request.fromStatus() || !product.getStatus().canChangeTo(request.status())) {
            throw new BusinessException(ProductErrorCode.PRODUCT_INVALID_STATUS);
        }
        product.changeStatus(request.status(), adminId);
    }

    /** 기본정보·상세내용 저장과 상태 변경이 겹치면 먼저 온 요청이 끝난 뒤 상태를 읽는다. */
    private Product lockProduct(long id) {
        return productRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND, "상품이 없습니다."));
    }

    /** 기존 상품 번호를 보존한 채 현재 판매상태에서 기본정보를 저장한다. */
    @Transactional
    public AdminProductSaveResponse update(
            @Positive long id, @Valid @NotNull ProductBasicInfoRequest request, @NotNull @Positive Long adminId) {
        Product product = lockProduct(id);
        validateBasicInfo(request);
        if (request.displayOrder() == null) {
            throw BusinessException.invalidField("displayOrder", "노출순서를 입력해 주세요.");
        }
        if (product.getStatus() == ProductStatus.ARCHIVED || product.getStatus() != request.status()) {
            throw new BusinessException(ProductErrorCode.PRODUCT_INVALID_STATUS);
        }

        product.updateBasicInfo(toBasicInfo(request, request.displayOrder()), adminId);
        return saveBasicInfo(product);
    }

    /**
     * 상세내용 여섯 칸을 저장한다(A-12). 칸마다 HTML을 걸러 앞뒤 빈칸을 지우고, 남는 것이 없으면 비운다. 기본정보·판매상태와
     * 이미지·일정·출발건은 그대로 두고, 바뀐 칸만 UPDATE한다({@code Product}의 {@code @DynamicUpdate}).
     */
    @Transactional
    public AdminProductSaveResponse updateDetail(
            @Positive long id, @NotNull ProductDetailUpdateRequest request, @NotNull @Positive Long adminId) {
        Product product = lockProduct(id);
        if (product.getStatus() == ProductStatus.ARCHIVED) {
            throw new BusinessException(ProductErrorCode.PRODUCT_INVALID_STATUS);
        }
        product.updateDetail(new Product.Detail(
                cleanHtml(request.highlightsHtml()),
                cleanHtml(request.detailHtml()),
                cleanHtml(request.includedHtml()),
                cleanHtml(request.excludedHtml()),
                cleanHtml(request.noticeHtml()),
                cleanHtml(request.cancelPolicyHtml())), adminId);
        return new AdminProductSaveResponse(
                product.getId(), product.getProductCode(), product.getName(), product.getStatus(), product.isVisible());
    }

    /** 관리자가 쓴 HTML을 거르고 앞뒤 빈칸을 지운다. 남는 것이 없으면 {@code null}(빈 편집기는 {@code ''}를 보낸다). */
    private static String cleanHtml(String html) {
        String clean = HtmlSanitizer.sanitize(html);
        if (clean == null) {
            return null;
        }
        String stripped = clean.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    /** 카테고리를 확인한 뒤 등록과 수정에서 함께 쓰는 기본정보로 바꾼다. */
    private Product.BasicInfo toBasicInfo(ProductBasicInfoRequest request, int displayOrder) {
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> BusinessException.invalidField("categoryId", "존재하지 않는 카테고리입니다."));
        return Product.BasicInfo.builder()
                .productCode(request.productCode())
                .category(category)
                .name(request.name())
                .summary(request.summary())
                .productType(request.productType())
                .regionType(request.regionType())
                .countryRegion(request.countryRegion())
                .nights(request.nights())
                .days(request.days())
                .defaultMinPax(request.defaultMinPax())
                .defaultMaxPax(request.defaultMaxPax())
                .depositType(request.depositType())
                .depositAmount(request.depositAmount())
                .depositRate(request.depositRate())
                .balanceDueDays(request.balanceDueDays())
                .visible(request.visible())
                .displayOrder(displayOrder)
                .build();
    }

    /** 기본정보를 저장하고 상품코드 유일성 제약에 걸리면 중복 오류로 돌려준다. */
    private AdminProductSaveResponse saveBasicInfo(Product product) {
        try {
            productRepository.saveAndFlush(product);
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && "travel_product_product_code_key".equals(violation.getConstraintName())) {
                throw new BusinessException(ProductErrorCode.PRODUCT_CODE_DUPLICATE);
            }
            throw e;
        }
        return new AdminProductSaveResponse(
                product.getId(), product.getProductCode(), product.getName(), product.getStatus(), product.isVisible());
    }

    /** 등록과 수정의 인원·예약금 조합을 확인한다. */
    private static void validateBasicInfo(ProductBasicInfoRequest request) {
        if (request.defaultMaxPax() != null && request.defaultMinPax() > request.defaultMaxPax()) {
            throw BusinessException.invalidField("defaultMaxPax", "최대 인원은 최소 인원보다 작을 수 없습니다.");
        }
        boolean fixed = request.depositType() == DepositType.FIXED;
        if (fixed && (request.depositAmount() == null || request.depositRate() != null)
                || !fixed && (request.depositAmount() != null || request.depositRate() == null)) {
            String field = fixed ? "depositAmount" : "depositRate";
            throw BusinessException.invalidField(field, "예약금 방식에 맞는 금액 또는 비율을 입력해 주세요.");
        }
    }

    /** 받은 정렬을 확인하고, 값이 같을 때를 위해 번호 내림차순(최근 등록 먼저)을 뒤에 붙인다. 보내지 않으면 노출순서. */
    private static Sort sortOf(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new BusinessException(CommonErrorCode.INVALID_INPUT, "지원하지 않는 정렬입니다.");
            }
        }
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort() : Sort.by("displayOrder");
        return sort.and(Sort.by(Sort.Direction.DESC, "id"));
    }

    /** 상품과 그 요약(없으면 {@code null})으로 목록 한 줄을 만든다. */
    private static AdminProductListItem toListItem(Product product, BookableSummary summary) {
        return new AdminProductListItem(
                product.getId(),
                product.getProductCode(),
                product.getName(),
                product.getCategory().getId(),
                product.getCategory().path(),
                product.getProductType(),
                product.getRegionType(),
                product.getNights(),
                product.getDays(),
                product.getStatus(),
                product.isVisible(),
                product.getDisplayOrder(),
                summary == null ? null : summary.minPrice(),
                summary == null ? null : summary.nextDepartureDate(),
                KoreaTime.toApi(product.getUpdatedAt()));
    }
}
