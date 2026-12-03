package com.ieumtour.product.dto;

import java.time.LocalDate;

/**
 * 한 상품의 "예약할 수 있는 출발건" 요약. API 응답이 아니라 서비스가 목록·상세의 칸을 채울 때 쓴다.
 * {@code DepartureRepository.findBookableSummaries}의 JPQL이 {@code select new …}로 바로 만든다.
 *
 * @param minPrice 성인 1인 최저가
 * @param nextDepartureDate 가장 이른 출발일
 * @param guaranteedCount 그중 출발확정인 출발건 수
 */
public record BookableSummary(Long productId, Long minPrice, LocalDate nextDepartureDate, Long guaranteedCount) {

    /** 출발확정이면서 예약할 수 있는 출발건이 있다. */
    public boolean guaranteed() {
        return guaranteedCount != null && guaranteedCount > 0;
    }
}
