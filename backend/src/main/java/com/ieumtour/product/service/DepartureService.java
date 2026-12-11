package com.ieumtour.product.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.BookingDeparture;
import com.ieumtour.product.dto.DeparturePriceResponse;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductImage;
import com.ieumtour.product.repository.DeparturePriceRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.ProductImageRepository;

import lombok.RequiredArgsConstructor;

/** 고객 쪽 출발건 조회. 다른 영역(예약)이 부르는 public 메서드를 둔다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DepartureService {

    private final DepartureRepository departureRepository;
    private final DeparturePriceRepository departurePriceRepository;
    private final ProductImageRepository productImageRepository;
    private final Clock clock;

    /**
     * 예약 신청서(C-10)용 출발건 하나와 그 상품 (#115). 보이는 출발건만 — 없거나 준비중·행사취소·지난 출발·숨긴 상품이면
     * {@code DEPARTURE_NOT_FOUND}. 예약할 수 없어도(정원 참·마감 지남·예약마감) {@code bookable=false}로 돌려준다.
     */
    public BookingDeparture getBookingDeparture(long departureId) {
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);
        Departure departure = departureRepository.findVisibleWithProduct(departureId, today)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));
        Product product = departure.getProduct();

        boolean bookable = !departureRepository.findBookableIds(List.of(departureId), today, now).isEmpty();
        List<DeparturePriceResponse> prices = departurePriceRepository.findByDepartureIdIn(List.of(departureId)).stream()
                .sorted(Comparator.comparing(DeparturePrice::getAgeType))
                .map(price -> new DeparturePriceResponse(price.getAgeType(), price.getPrice(), price.getAgeRuleText()))
                .toList();
        // 노출순서대로 오므로 처음 것이 대표 이미지다.
        String thumbnailUrl = productImageRepository.findThumbnails(List.of(product.getId())).stream()
                .findFirst().map(ProductImage::getFileUrl).orElse(null);

        return new BookingDeparture(
                departure.getId(),
                departure.getDepartureDate(),
                departure.getReturnDate(),
                departure.getStartTime(),
                departure.getDeparturePlace(),
                departure.getFlightInfo(),
                departure.getStatus(),
                departure.remainingPax(),
                bookable,
                KoreaTime.toApi(departure.getBookingDeadline()),
                prices,
                product.getId(),
                product.getName(),
                product.getProductType(),
                thumbnailUrl,
                product.getRegionType(),
                product.getNights(),
                product.getDays(),
                product.getDepositType(),
                product.getDepositAmount(),
                product.getDepositRate(),
                product.getBalanceDueDays(),
                // shortcut: 1인실 옵션 표(#141)가 아직 없어 언제나 null. ProductOptionService.findSingleRoomOption이 들어오면 그것으로 채운다.
                null);
    }
}
