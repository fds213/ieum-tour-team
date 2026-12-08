package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.AdminItineraryResponse;
import com.ieumtour.product.repository.ProductItineraryRepository;
import com.ieumtour.product.repository.ProductRepository;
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

    /** 상품의 일정을 일차 순으로 모두 읽는다. 판매상태·노출과 상관없이 읽고, 일정이 없으면 빈 목록이다. */
    public List<AdminItineraryResponse> getItineraries(long productId) {
        if (!productRepository.existsById(productId)) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND, "상품이 없습니다.");
        }
        return itineraryRepository.findByProductIdOrderByDayNo(productId).stream()
                .map(AdminItineraryResponse::from)
                .toList();
    }
}
