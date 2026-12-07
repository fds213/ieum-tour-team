package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminDepartureListItem;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.repository.DeparturePriceRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.ProductRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 출발일 관리(A-20·A-21) 조회 (docs/api/product.md 3장). 상태·상품 노출과 상관없이 모두 다룬다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDepartureService {

    private final ProductRepository productRepository;
    private final DepartureRepository departureRepository;
    private final DeparturePriceRepository departurePriceRepository;
    private final Clock clock;

    /**
     * 한 상품의 한 달 치 출발건(A-20 목록·달력). statuses가 비면 모두, 있으면 그 상태만(지난 출발건은 DEPARTED로 보고 거른다).
     * 쿼리는 출발건·예약 가능 번호·성인 가격 세 번만 나간다.
     */
    public List<AdminDepartureListItem> getDepartures(long productId, YearMonth month, List<DepartureStatus> statuses) {
        // ① 상품이 없으면 404
        if (!productRepository.existsById(productId)) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
        }
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);

        // ② 그 달 출발건 전부
        List<Departure> departures =
                departureRepository.findAllInRange(productId, month.atDay(1), month.atEndOfMonth());
        if (departures.isEmpty()) {
            return List.of();
        }
        List<Long> departureIds = departures.stream().map(Departure::getId).toList();

        // ③ 예약 가능한 번호, ④ 성인 가격 — 각각 한 번에
        Set<Long> bookableIds = new HashSet<>(departureRepository.findBookableIds(departureIds, today, now));
        Map<Long, Long> adultPrices = findAdultPrices(departureIds);

        // ⑤ 지난 출발건은 DEPARTED로 보고 거르기, ⑥ 한 줄씩 옮기기
        return departures.stream()
                .filter(departure -> statuses == null || statuses.isEmpty()
                        || statuses.contains(statusOn(departure, today)))
                .map(departure -> new AdminDepartureListItem(
                        departure.getId(),
                        departure.getDepartureCode(),
                        departure.getDepartureDate(),
                        departure.getReturnDate(),
                        departure.getStartTime(),
                        departure.getFlightInfo(),
                        statusOn(departure, today),
                        departure.getReservedPax(),
                        departure.getMinPax(),
                        departure.getMaxPax(),
                        departure.remainingPax(),
                        bookableIds.contains(departure.getId()),
                        adultPrices.get(departure.getId()),
                        KoreaTime.toApi(departure.getBookingDeadline())))
                .toList();
    }

    /** 화면에 보일 상태: 출발일이 오늘보다 앞이면 칸 값과 상관없이 DEPARTED(PR #33 결정). */
    private static DepartureStatus statusOn(Departure departure, LocalDate today) {
        return departure.getDepartureDate().isBefore(today) ? DepartureStatus.DEPARTED : departure.getStatus();
    }

    /** 출발건마다 성인 1인 가격. 출발건마다 ADULT 행은 꼭 있다(erd.md 3.6). */
    private Map<Long, Long> findAdultPrices(List<Long> departureIds) {
        return departurePriceRepository.findByDepartureIdIn(departureIds).stream()
                .filter(price -> price.getAgeType() == AgeType.ADULT)
                .collect(Collectors.toMap(price -> price.getDeparture().getId(), DeparturePrice::getPrice));
    }
}
