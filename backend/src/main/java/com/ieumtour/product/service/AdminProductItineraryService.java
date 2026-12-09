package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.HtmlSanitizer;
import com.ieumtour.product.dto.AdminItineraryResponse;
import com.ieumtour.product.dto.AdminItinerarySaveRequest;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductItinerary;
import com.ieumtour.product.repository.ProductItineraryRepository;
import com.ieumtour.product.repository.ProductRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 화면의 일차별 일정(A-14, docs/api/product.md 「A-14 일정」). 기본정보는 {@link AdminProductService}. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminProductItineraryService {

    private final ProductRepository productRepository;
    private final ProductItineraryRepository itineraryRepository;
    private final Clock clock;

    /** 상품의 일정을 일차 순으로 모두 읽는다. 판매상태·노출과 상관없이 읽고, 일정이 없으면 빈 목록이다. */
    public List<AdminItineraryResponse> getItineraries(long productId) {
        if (!productRepository.existsById(productId)) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND, "상품이 없습니다.");
        }
        return itineraryRepository.findByProductIdOrderByDayNo(productId).stream()
                .map(AdminItineraryResponse::from)
                .toList();
    }

    /**
     * 일정을 통째로 바꾼다. 한 트랜잭션에서 ① 상품의 수정자·수정 시각을 바꾸며 상품 행을 잠그고 ② 옛 일차를 모두 지운 뒤 ③ 보낸
     * 순서대로 1일차부터 새로 넣는다. 중간에 실패하면 모두 되돌려 이전 일정이 그대로 남는다. 저장한 뒤의 일정을 돌려준다.
     */
    @Transactional
    public List<AdminItineraryResponse> saveItineraries(long productId, AdminItinerarySaveRequest request, long adminId) {
        // 먼저 다듬고 검사한다 — 입력이 잘못됐으면 아무것도 바꾸지 않는다
        List<ProductItinerary.Content> contents = new ArrayList<>();
        for (int i = 0; i < request.days().size(); i++) {
            contents.add(toContent(request.days().get(i), i));
        }

        // ① 상품 행을 잠그고 수정자·수정 시각을 바꾼다 — 같은 상품을 동시에 저장하면 뒤에 온 쪽은 여기서 기다린다
        if (productRepository.markUpdated(productId, adminId, clock.instant()) == 0) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND, "상품이 없습니다.");
        }

        // ② 옛 일차를 지우고 ③ 보낸 순서대로 1일차부터 넣는다
        itineraryRepository.deleteAllOfProduct(productId);
        Product product = productRepository.getReferenceById(productId);
        List<ProductItinerary> days = new ArrayList<>();
        for (int i = 0; i < contents.size(); i++) {
            days.add(ProductItinerary.create(product, i + 1, contents.get(i), adminId));
        }
        return itineraryRepository.saveAll(days).stream()
                .map(AdminItineraryResponse::from)
                .toList();
    }

    /** 일차 하나를 저장할 값으로 다듬는다. 글은 앞뒤 빈칸을 지우고(남는 것이 없으면 비움), 내용 HTML은 거른다. 제목이 비면 400. */
    private static ProductItinerary.Content toContent(AdminItinerarySaveRequest.Day day, int index) {
        String title = strip(day.title());
        if (title == null) {
            throw BusinessException.invalidField("days[" + index + "].title", "제목을 입력해 주세요.");
        }
        return new ProductItinerary.Content(
                title,
                strip(HtmlSanitizer.sanitize(day.contentHtml())),
                strip(day.hotel()),
                strip(day.mealBreakfast()),
                strip(day.mealLunch()),
                strip(day.mealDinner()));
    }

    /** 앞뒤 빈칸(전각 빈칸 포함)을 지운다. 남는 것이 없으면 {@code null}. */
    private static String strip(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
