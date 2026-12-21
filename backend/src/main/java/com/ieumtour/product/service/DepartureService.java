package com.ieumtour.product.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.BookingDeparture;
import com.ieumtour.product.dto.DepartureBookedTravelers;
import com.ieumtour.product.dto.DeparturePriceResponse;
import com.ieumtour.product.dto.ProductDeparture;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductImage;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.repository.DeparturePriceRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.DepartureRosterRepository;
import com.ieumtour.product.repository.ProductImageRepository;
import com.ieumtour.product.repository.ProductRepository;
import com.ieumtour.reservation.entity.ReservationChannel;

import lombok.RequiredArgsConstructor;

/** 고객 쪽 출발건 조회 — C-04 출발일(#407에서 ProductService에서 옮김)과 다른 영역(예약)이 부르는 public 메서드. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DepartureService {

    private final DepartureRepository departureRepository;
    private final DeparturePriceRepository departurePriceRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductRepository productRepository;
    private final DepartureRosterRepository rosterRepository;
    private final ProductOptionService productOptionService;
    private final Clock clock;

    /**
     * 한 상품의 한 달 치 보이는 출발건 (C-04 출발일). 예약할 수 있는지와 남은 자리, 예약 인원을 계산해 담는다.
     * 상품이 없거나 보이지 않으면 404. 쿼리는 상품 확인·출발건·예약 가능 번호·가격·예약 인원 다섯 번이다.
     */
    public List<ProductDeparture> getDepartures(long productId, YearMonth month) {
        if (!productRepository.existsByIdAndStatusAndVisibleTrue(productId, ProductStatus.ON_SALE)) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
        }
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);

        List<Departure> departures =
                departureRepository.findVisible(productId, month.atDay(1), month.atEndOfMonth(), today);
        if (departures.isEmpty()) {
            return List.of();
        }
        List<Long> departureIds = departures.stream().map(Departure::getId).toList();
        Set<Long> bookableIds = new HashSet<>(departureRepository.findBookableIds(departureIds, today, now));
        Map<Long, List<DeparturePriceResponse>> prices = findPrices(departureIds);
        // 예약 인원은 홈페이지 신청만 센다(#407). 빼는 상태는 A-23 명단과 같다(취소완료·예약불가)
        Map<Long, Long> booked = rosterRepository.sumBookedTravelers(
                        departureIds, ReservationChannel.WEB, AdminDepartureRosterService.INACTIVE).stream()
                .collect(Collectors.toMap(DepartureBookedTravelers::departureId, DepartureBookedTravelers::travelers));

        return departures.stream()
                .map(departure -> new ProductDeparture(
                        departure.getId(),
                        departure.getDepartureDate(),
                        departure.getReturnDate(),
                        departure.getStartTime(),
                        departure.getDeparturePlace(),
                        departure.getFlightInfo(),
                        departure.getStatus(),
                        departure.remainingPax(),
                        bookableIds.contains(departure.getId()),
                        KoreaTime.toApi(departure.getBookingDeadline()),
                        prices.getOrDefault(departure.getId(), List.of()),
                        Math.toIntExact(booked.getOrDefault(departure.getId(), 0L)),
                        departure.getMinPax()))
                .toList();
    }

    /** 출발건마다 연령별 가격, {@code ADULT}·{@code CHILD}·{@code INFANT} 순(enum에 적은 순서). */
    private Map<Long, List<DeparturePriceResponse>> findPrices(List<Long> departureIds) {
        return departurePriceRepository.findByDepartureIdIn(departureIds).stream()
                .sorted(Comparator.comparing(DeparturePrice::getAgeType))
                .collect(Collectors.groupingBy(
                        price -> price.getDeparture().getId(),
                        Collectors.mapping(
                                price -> new DeparturePriceResponse(
                                        price.getAgeType(), price.getPrice(), price.getAgeRuleText()),
                                Collectors.toList())));
    }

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
                // 노출을 끈 옵션은 고를 수 없으므로 null이다(#141).
                productOptionService.findSingleRoomOption(product.getId()).orElse(null));
    }
}
