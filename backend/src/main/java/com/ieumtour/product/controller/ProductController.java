package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.product.dto.CategoryResponse;
import com.ieumtour.product.dto.MainResponse;
import com.ieumtour.product.dto.ProductCollectionResponse;
import com.ieumtour.product.dto.ProductDeparture;
import com.ieumtour.product.dto.ProductDetail;
import com.ieumtour.product.dto.ProductListItem;
import com.ieumtour.product.dto.ProductSearchCondition;
import com.ieumtour.product.service.DepartureService;
import com.ieumtour.product.service.ProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 고객 화면의 상품·카테고리 API. 명세: docs/api/product.md 2장 (C-01, C-02, C-03, C-04, C-50).
 *
 * <p>컨트롤러는 요청 값을 받아 서비스를 부르고 {@link ApiResponse}로 감싸기만 한다. 업무 규칙은 서비스에 둔다.
 * Legacy의 {@code @Controller} + JSP와 달리 {@code @RestController}는 돌려준 객체를 JSON으로 바꿔 보낸다.
 */
@RestController
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;
    private final DepartureService departureService;

    /** 메인(C-01)의 상품 묶음·출발건·공지 요약을 조회한다. */
    @GetMapping("/api/main")
    public ApiResponse<MainResponse> main() {
        return ApiResponse.ok(productService.getMain());
    }

    /** 카테고리 메뉴(C-50): 보이는 카테고리 2단계 나무. */
    @GetMapping("/api/categories")
    public ApiResponse<List<CategoryResponse>> categories() {
        return ApiResponse.ok(productService.getCategories());
    }

    /** 기획전 메뉴(C-50): 보이는 상품이 없어도 노출한 묶음은 보낸다. */
    @GetMapping("/api/collections")
    public ApiResponse<List<ProductCollectionResponse>> collections() {
        return ApiResponse.ok(productService.getCollections());
    }

    /** 상품 목록·검색(C-02): {@code ?categoryId=12&month=2027-01&page=0&size=20&sort=minPrice,asc} */
    @GetMapping("/api/products")
    public ApiResponse<PagedModel<ProductListItem>> list(@Valid ProductSearchCondition condition, Pageable pageable) {
        return ApiResponse.ok(new PagedModel<>(productService.getProducts(condition, pageable)));
    }

    /** 상품 상세(C-04). */
    @GetMapping("/api/products/{id}")
    public ApiResponse<ProductDetail> get(@PathVariable long id) {
        return ApiResponse.ok(productService.getProduct(id));
    }

    /** 한 달 치 출발건(C-04 출발일). {@code month}는 {@code 2026-12} 모양(필수). DB 날짜 범위 밖 연도는 조회 전에 400(#114). */
    @GetMapping("/api/products/{id}/departures")
    public ApiResponse<List<ProductDeparture>> departures(
            @PathVariable long id,
            @RequestParam @Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])", message = "달은 YYYY-MM 형식으로 입력해 주세요.")
            String month) {
        return ApiResponse.ok(departureService.getDepartures(id, YearMonth.parse(month)));
    }
}
