package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminCategory;
import com.ieumtour.product.dto.AdminProductEditResponse;
import com.ieumtour.product.dto.AdminProductListItem;
import com.ieumtour.product.dto.AdminProductSearchCondition;
import com.ieumtour.product.dto.AdminProductSaveResponse;
import com.ieumtour.product.dto.BookableSummary;
import com.ieumtour.product.dto.ProductBasicInfoRequest;
import com.ieumtour.product.entity.Category;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.Product;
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
import java.util.ArrayList;
import java.util.HashMap;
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

/** 관리자 화면의 상품 기본정보 저장과 상품·카테고리 조회 (docs/api/product.md 3장). */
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

    /** 카테고리 나무 (A-10, A-16). 숨긴 카테고리도 담는다. 같은 단계는 노출순서 → 번호 순. */
    public List<AdminCategory> getCategories() {
        List<Category> categories = categoryRepository.findAll(Sort.by("displayOrder", "id"));
        Map<Long, List<AdminCategory>> children = new HashMap<>();
        for (Category category : categories) {
            if (category.getParent() != null) {
                children.computeIfAbsent(category.getParent().getId(), id -> new ArrayList<>())
                        .add(toAdminCategory(category, List.of()));
            }
        }
        return categories.stream()
                .filter(category -> category.getParent() == null)
                .map(category -> toAdminCategory(category, children.getOrDefault(category.getId(), List.of())))
                .toList();
    }

    /** 관리자가 입력한 기본정보를 저장하고 새 상품 번호를 돌려준다. */
    @Transactional
    public AdminProductSaveResponse create(@Valid @NotNull ProductBasicInfoRequest request, @NotNull @Positive Long adminId) {
        validateBasicInfo(request);
        if (request.status() != ProductStatus.DRAFT && request.status() != ProductStatus.ON_SALE) {
            throw BusinessException.invalidField("status", "등록 시 준비중 또는 판매중을 선택해 주세요.");
        }

        int displayOrder = request.displayOrder() == null ? 0 : request.displayOrder();
        return saveBasicInfo(Product.register(toBasicInfo(request, displayOrder), request.status(), adminId));
    }

    /** 기존 상품 번호를 보존한 채 현재 판매상태에서 기본정보를 저장한다. */
    @Transactional
    public AdminProductSaveResponse update(
            @Positive long id, @Valid @NotNull ProductBasicInfoRequest request, @NotNull @Positive Long adminId) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND, "상품이 없습니다."));
        validateBasicInfo(request);
        if (request.displayOrder() == null) {
            throw BusinessException.invalidField("displayOrder", "노출순서를 입력해 주세요.");
        }
        // 명세의 판매상태 전이·보관 상품 수정 범위가 정해지면 이 검사를 맞춘다.
        if (product.getStatus() == ProductStatus.ARCHIVED || product.getStatus() != request.status()) {
            throw new BusinessException(ProductErrorCode.PRODUCT_INVALID_STATUS);
        }

        product.updateBasicInfo(toBasicInfo(request, request.displayOrder()), adminId);
        return saveBasicInfo(product);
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
        if (request.defaultMinPax() > request.defaultMaxPax()) {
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

    /** 카테고리 하나를 응답 모양으로. */
    private static AdminCategory toAdminCategory(Category category, List<AdminCategory> children) {
        return new AdminCategory(
                category.getId(), category.getName(), category.isVisible(), category.getDisplayOrder(), children);
    }
}
