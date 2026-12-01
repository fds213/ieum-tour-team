package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.YearMonth;

/**
 * {@code GET /api/products}의 검색 조건(주소 뒤 값). 명세: product.md C-02. 보내지 않은 조건은 {@code null}이다.
 *
 * <p>Legacy에서 {@code request.getParameter("q")}로 하나씩 꺼내던 값을 Spring이 record 하나에 담아 준다.
 *
 * @param q 상품명·지역·상품코드에 들어간 글자(대소문자 무시)
 * @param departureStatus {@code GUARANTEED}만 받는다
 */
public record ProductSearchCondition(
        Long categoryId,
        String q,
        @PositiveOrZero Integer daysFrom,
        @PositiveOrZero Integer daysTo,
        YearMonth month,
        DepartureStatus departureStatus) {}
