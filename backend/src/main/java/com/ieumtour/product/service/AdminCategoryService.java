package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.AdminCategory;
import com.ieumtour.product.dto.AdminCategoryOrderRequest;
import com.ieumtour.product.dto.AdminCategorySaveRequest;
import com.ieumtour.product.entity.Category;
import com.ieumtour.product.repository.CategoryRepository;
import com.ieumtour.product.repository.ProductRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * 관리자 화면의 카테고리 나무 조회(A-10, A-16)와 등록·수정·순서 바꾸기·삭제(A-16). 명세: docs/api/product.md 「A-16 카테고리」.
 * 카테고리는 2단계(최상위 › 하위)까지다.
 */
@Service
@RequiredArgsConstructor
@Validated
@Transactional(readOnly = true)
public class AdminCategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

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
                .filter(Category::isTopLevel)
                .map(category -> toAdminCategory(category, children.getOrDefault(category.getId(), List.of())))
                .toList();
    }

    /** 카테고리를 만들어 같은 단계의 맨 뒤에 붙인다. 상위는 최상위 카테고리만 된다. */
    @Transactional
    public AdminCategory create(@Valid @NotNull AdminCategorySaveRequest request, @NotNull @Positive Long adminId) {
        String name = nameOf(request);
        Category parent = null;
        if (request.parentId() != null) {
            parent = lockAll(List.of(request.parentId())).get(request.parentId());
            checkParent(parent);
        }
        Category category = Category.create(name, parent, request.visible(), nextDisplayOrder(parent), adminId);
        categoryRepository.save(category);
        return toAdminCategory(category, List.of());
    }

    /** 이름·상위·노출을 통째로 고친다. 상위가 바뀌면 새 단계의 맨 뒤로 가고, 그대로면 노출순서도 그대로다. */
    @Transactional
    public AdminCategory update(
            @Positive long id, @Valid @NotNull AdminCategorySaveRequest request, @NotNull @Positive Long adminId) {
        String name = nameOf(request);
        Long parentId = request.parentId();
        if (parentId != null && parentId == id) {
            throw BusinessException.invalidField("parentId", "자기 자신을 상위 카테고리로 둘 수 없습니다.");
        }

        Map<Long, Category> locked = lockAll(parentId == null ? List.of(id) : List.of(id, parentId));
        Category category = locked.get(id);
        if (category == null) {
            throw new BusinessException(ProductErrorCode.CATEGORY_NOT_FOUND);
        }
        Category parent = parentId == null ? null : locked.get(parentId);
        if (parentId != null) {
            checkParent(parent);
        }

        List<Category> children = categoryRepository.findByParentIdOrderByDisplayOrderAscIdAsc(id);
        if (parent != null && !children.isEmpty()) {
            throw BusinessException.invalidField(
                    "parentId", "하위 카테고리가 있는 카테고리는 다른 카테고리 아래로 옮길 수 없습니다(3단계가 됩니다).");
        }
        if (!Objects.equals(idOf(category.getParent()), parentId)) {
            category.moveTo(parent, nextDisplayOrder(parent), adminId);
        }
        category.update(name, request.visible(), adminId);
        return toAdminCategory(category, children.stream().map(child -> toAdminCategory(child, List.of())).toList());
    }

    /**
     * 한 단계 안의 노출순서를 보낸 순서대로 1부터 다시 매기고, 바뀐 뒤의 전체 나무를 돌려준다. 그 단계의 카테고리(상위가 있으면
     * 상위까지)를 먼저 잠그고 읽는다 — 그사이 다른 관리자가 옮긴 카테고리를 옛 상위로 되돌리지 않고, 옮긴 결과를 보고 400을 낸다.
     * 잠그기 전에 이 카테고리들을 읽지 않는다(먼저 읽으면 잠근 뒤에도 영속성 컨텍스트의 옛 값을 본다).
     */
    @Transactional
    public List<AdminCategory> reorder(@Valid @NotNull AdminCategoryOrderRequest request, @NotNull @Positive Long adminId) {
        Long parentId = request.parentId();
        List<Category> locked = parentId == null
                ? categoryRepository.findTopLevelForUpdate()
                : categoryRepository.findWithChildrenForUpdate(parentId);
        Map<Long, Category> level = locked.stream()
                .filter(category -> !category.getId().equals(parentId))
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        List<Long> ids = request.categoryIds();
        if (ids.size() != level.size() || !level.keySet().equals(new HashSet<>(ids))) {
            throw BusinessException.invalidField(
                    "categoryIds", "그 단계의 카테고리와 맞지 않습니다. 나무를 다시 불러와 주세요.");
        }
        for (int i = 0; i < ids.size(); i++) {
            level.get(ids.get(i)).changeDisplayOrder(i + 1, adminId);
        }
        return getCategories();
    }

    /** 하위 카테고리도 상품도 없는 카테고리만 행을 지운다. 쓰이는 카테고리는 숨기기로 감춘다. */
    @Transactional
    public void delete(@Positive long id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.CATEGORY_NOT_FOUND));
        if (categoryRepository.existsByParentId(id)) {
            throw new BusinessException(
                    ProductErrorCode.CATEGORY_IN_USE, "하위 카테고리가 있어 지울 수 없습니다. 하위를 먼저 옮기거나 지우고, 감추려면 숨기기를 쓰세요.");
        }
        if (productRepository.existsByCategoryId(id)) {
            throw new BusinessException(
                    ProductErrorCode.CATEGORY_IN_USE, "이 카테고리에 상품이 있어 지울 수 없습니다. 감추려면 숨기기를 쓰세요.");
        }
        try {
            categoryRepository.delete(category);
            categoryRepository.flush();
        } catch (DataIntegrityViolationException e) {
            // 확인한 뒤 지우기 전에 다른 관리자가 이 카테고리에 상품이나 하위를 달았다 — 외래 키가 막는다.
            throw new BusinessException(ProductErrorCode.CATEGORY_IN_USE);
        }
    }

    /** 앞뒤 빈칸(전각 빈칸 포함)을 지운 이름. 지운 뒤 비면 400. */
    private static String nameOf(AdminCategorySaveRequest request) {
        String name = request.name().strip();
        if (name.isEmpty()) {
            throw BusinessException.invalidField("name", "이름을 입력해 주세요.");
        }
        return name;
    }

    /** 상위로 고른 카테고리가 있고 최상위인지 본다(2단계까지). */
    private static void checkParent(Category parent) {
        if (parent == null) {
            throw BusinessException.invalidField("parentId", "존재하지 않는 카테고리입니다.");
        }
        if (!parent.isTopLevel()) {
            throw BusinessException.invalidField("parentId", "하위 카테고리 아래에는 둘 수 없습니다(2단계까지).");
        }
    }

    /** 번호로 잠가 읽은 카테고리들. 없는 번호는 빠진다. */
    private Map<Long, Category> lockAll(List<Long> ids) {
        return categoryRepository.findAllByIdForUpdate(ids).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
    }

    /** 한 단계(같은 상위 아래, 또는 최상위끼리)의 카테고리들. */
    private List<Category> siblings(Long parentId) {
        return parentId == null
                ? categoryRepository.findByParentIsNullOrderByDisplayOrderAscIdAsc()
                : categoryRepository.findByParentIdOrderByDisplayOrderAscIdAsc(parentId);
    }

    /** 그 단계의 맨 뒤 노출순서 = 가장 큰 값 + 1. 빈 단계면 1. */
    private int nextDisplayOrder(Category parent) {
        return siblings(idOf(parent)).stream().mapToInt(Category::getDisplayOrder).max().orElse(0) + 1;
    }

    /** 카테고리 번호. 최상위의 상위처럼 비면 null. */
    private static Long idOf(Category category) {
        return category == null ? null : category.getId();
    }

    /** 카테고리 하나를 응답 모양으로. */
    private static AdminCategory toAdminCategory(Category category, List<AdminCategory> children) {
        return new AdminCategory(
                category.getId(), category.getName(), category.isVisible(), category.getDisplayOrder(), children);
    }
}
