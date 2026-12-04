package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminCategory;
import com.ieumtour.product.dto.AdminProductEditResponse;
import com.ieumtour.product.dto.AdminProductListItem;
import com.ieumtour.product.dto.AdminProductSearchCondition;
import com.ieumtour.product.dto.BookableSummary;
import com.ieumtour.product.entity.Category;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.repository.CategoryRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.ProductRepository;
import com.ieumtour.product.repository.ProductSpecs;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 화면의 상품·카테고리 조회 (docs/api/product.md 3장). 판매상태·노출과 상관없이 모두 다룬다. */
@Service
@RequiredArgsConstructor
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
