package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminDeparture;
import com.ieumtour.product.dto.AdminDepartureListItem;
import com.ieumtour.product.dto.AdminDepartureStatusRequest;
import com.ieumtour.product.dto.DeparturePriceResponse;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.repository.DeparturePriceRepository;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.ProductRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.EnumSet;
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
     * 한 상품의 한 달 치 출발건(A-20 목록·달력). statuses가 비면 모두, 있으면 그 상태만(지난 모객중·출발확정·예약마감은 DEPARTED로 보고 거른다).
     * 쿼리는 상품 확인·출발건·예약 가능 번호·성인 가격 네 번만 나간다.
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

        // ⑤ 화면에 보일 상태(statusOn)로 거르기, ⑥ 한 줄씩 옮기기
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

    /** 출발건 하나(A-21 수정 양식). 상태와 상관없이 읽는다. 없으면 DEPARTURE_NOT_FOUND. */
    public AdminDeparture getDeparture(long id) {
        Departure departure = departureRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));
        LocalDate today = LocalDate.now(clock);
        boolean bookable = !departureRepository.findBookableIds(List.of(id), today, Instant.now(clock)).isEmpty();
        Product product = departure.getProduct();   // 지연 로딩 — 트랜잭션 안이라 여기서 한 번 읽는다

        List<DeparturePriceResponse> prices = departurePriceRepository.findByDepartureIdIn(List.of(id)).stream()
                .sorted(Comparator.comparing(DeparturePrice::getAgeType))
                .map(price -> new DeparturePriceResponse(price.getAgeType(), price.getPrice(), price.getAgeRuleText()))
                .toList();

        return new AdminDeparture(
                departure.getId(),
                product.getId(),
                product.getProductCode(),
                product.getName(),
                departure.getDepartureCode(),
                departure.getDepartureDate(),
                departure.getReturnDate(),
                departure.getStartTime(),
                departure.getDeparturePlace(),
                departure.getFlightInfo(),
                departure.getMinPax(),
                departure.getMaxPax(),
                departure.getReservedPax(),
                departure.remainingPax(),
                bookable,
                KoreaTime.toApi(departure.getBookingDeadline()),
                statusOn(departure, today),
                departure.getAdminNote(),
                prices,
                KoreaTime.toApi(departure.getCreatedAt()),
                KoreaTime.toApi(departure.getUpdatedAt()));
    }

    /**
     * 출발건 상태 바꾸기(A-20). 잠가 읽은 뒤 확인하고 바꾼다 — 두 관리자가 동시에 눌러도 한 사람만 바꾼다.
     * 출발일이 지났거나, 지금 상태가 fromStatus와 다르거나, 그 방향으로 갈 수 없으면 DEPARTURE_INVALID_STATUS.
     */
    @Transactional
    public void changeStatus(long id, AdminDepartureStatusRequest request) {
        // ① 잠가 읽기 — 같은 출발건을 바꾸려는 다른 트랜잭션은 여기서 기다린다
        Departure departure = departureRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));

        // ② 확인 세 가지
        boolean departed = departure.getDepartureDate().isBefore(LocalDate.now(clock));
        boolean sameAsSeen = departure.getStatus() == request.fromStatus();
        boolean allowed = departure.getStatus().canChangeTo(request.status());
        if (departed || !sameAsSeen || !allowed) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_INVALID_STATUS);
        }

        // ③ 바꾸기 — save 없이 트랜잭션이 끝날 때 UPDATE가 나간다(변경 감지)
        departure.changeStatus(request.status());
    }

    /**
     * 화면에 보일 상태: 출발일이 오늘보다 앞이고 모객중·출발확정·예약마감이면 DEPARTED(#93 리뷰 (가)).
     * 준비중·행사취소는 출발일이 지나도 칸 값 그대로 — 떠난 적이 없다.
     */
    private static DepartureStatus statusOn(Departure departure, LocalDate today) {
        boolean past = departure.getDepartureDate().isBefore(today);
        boolean ran = EnumSet.of(DepartureStatus.OPEN, DepartureStatus.GUARANTEED, DepartureStatus.CLOSED)
                .contains(departure.getStatus());
        return past && ran ? DepartureStatus.DEPARTED : departure.getStatus();
    }

    /** 출발건마다 성인 1인 가격. 출발건마다 ADULT 행은 꼭 있다(erd.md 3.6). */
    private Map<Long, Long> findAdultPrices(List<Long> departureIds) {
        return departurePriceRepository.findByDepartureIdIn(departureIds).stream()
                .filter(price -> price.getAgeType() == AgeType.ADULT)
                .collect(Collectors.toMap(price -> price.getDeparture().getId(), DeparturePrice::getPrice));
    }
}
