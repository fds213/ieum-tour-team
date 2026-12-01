package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.product.dto.ProductListItem;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.Sort;

/**
 * 고객 상품 목록의 정렬 (product.md C-02). 명세에 없는 정렬은 400이다.
 *
 * <p>목록은 먼저 추천순(노출순서 → 최근 등록 → 번호)으로 읽고, 고른 정렬로 다시 줄 세운다. Java의 {@code List.sort}는 값이 같은
 * 것끼리 원래 순서를 지키므로 값이 같으면 추천순으로 이어진다 — 둘째 기준이 없으면 쪽을 넘길 때 상품이 겹치거나 빠진다.
 */
enum ProductSort {
    /** 보내지 않음: 추천순 그대로 */
    RECOMMENDED(null),
    /** {@code minPrice,asc} — 최저가가 없는 상품은 맨 뒤 */
    MIN_PRICE_ASC(Comparator.comparing(ProductListItem::minPrice, Comparator.nullsLast(Comparator.<Long>naturalOrder()))),
    /** {@code minPrice,desc} — 최저가가 없는 상품은 맨 뒤 */
    MIN_PRICE_DESC(Comparator.comparing(ProductListItem::minPrice, Comparator.nullsLast(Comparator.<Long>reverseOrder()))),
    /** {@code nextDepartureDate,asc} — 출발일이 없는 상품은 맨 뒤 */
    NEXT_DEPARTURE_DATE_ASC(Comparator.comparing(
            ProductListItem::nextDepartureDate, Comparator.nullsLast(Comparator.<LocalDate>naturalOrder())));

    private final Comparator<ProductListItem> comparator;

    ProductSort(Comparator<ProductListItem> comparator) {
        this.comparator = comparator;
    }

    /** 추천순으로 놓인 목록을 이 정렬로 다시 줄 세운다(목록을 직접 바꾼다). */
    void sort(List<ProductListItem> items) {
        if (comparator != null) {
            items.sort(comparator);
        }
    }

    /** 주소의 {@code sort=칸,방향}(Spring의 {@link Sort})에 맞는 정렬을 고른다. */
    static ProductSort from(Sort sort) {
        if (sort.isUnsorted()) {
            return RECOMMENDED;
        }
        if (sort.stream().count() == 1) {
            Sort.Order order = sort.iterator().next();
            if (order.getProperty().equals("minPrice")) {
                return order.isAscending() ? MIN_PRICE_ASC : MIN_PRICE_DESC;
            }
            if (order.getProperty().equals("nextDepartureDate") && order.isAscending()) {
                return NEXT_DEPARTURE_DATE_ASC;
            }
        }
        throw new BusinessException(CommonErrorCode.INVALID_INPUT, "지원하지 않는 정렬입니다.");
    }
}
