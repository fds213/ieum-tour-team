package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ProductStatus;
import java.util.List;

/**
 * {@code GET /api/admin/products}의 검색 조건 (product.md A-10). 보내지 않은 조건은 {@code null}이다.
 *
 * @param q 상품명·상품코드에 들어간 글자(대소문자 무시)
 * @param status 여럿이면 같은 이름을 여러 번 보낸다({@code status=DRAFT&status=STOPPED})
 */
public record AdminProductSearchCondition(String q, Long categoryId, List<ProductStatus> status, Boolean visible) {}
