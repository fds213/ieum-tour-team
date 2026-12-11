package com.ieumtour.product.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.repository.DeparturePriceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.repository.DepartureRepository;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

/**
 * 출발건 좌석 잡기·풀기 (이슈 #14). 예약 영역이 예약을 바꾸는 트랜잭션 안에서만 부른다.
 * 출발건 한 줄을 비관적 잠금으로 읽어, 동시에 신청해도 정원을 넘지 않게 한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DepartureSeatService {

    private final DepartureRepository departureRepository;
    private final DeparturePriceRepository departurePriceRepository;
    private final Clock clock;
    private final EntityManager entityManager;

    /**
     * 예약 금액 계산용으로 출발건의 연령별 1인 판매가를 돌려준다. 할인 이벤트가 정해지면 여기서 할인가를 돌려준다.
     * 출발건 행을 잠근 상태에서 가격을 읽도록 {@code occupySeats}로 좌석을 확보한 뒤 호출한다.
     */
    public Map<AgeType, Long> getUnitPrices(long departureId) {
        Map<AgeType, Long> prices = new EnumMap<>(AgeType.class);
        for (DeparturePrice price : departurePriceRepository.findByDepartureIdIn(List.of(departureId))) {
            prices.put(price.getAgeType(), price.getPrice());
        }
        return prices;
    }

    /** 손님 신청(C-10) 때 자리를 잡는다. 관리자 대리 등록(A-33)은 정원을 넘길 수 있으니 occupySeatsByAdmin을 쓴다. 예약받는 중이 아니면 DEPARTURE_NOT_BOOKABLE, 자리가 모자라면 DEPARTURE_FULL. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void occupySeats(Long departureId, int seats) {
        if (isZero(seats)) {
            return;
        }
        Departure departure = lock(departureId);
        if (!isBookable(departure)) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        }
        addSeats(departure, seats);
    }

    /** 관리자 대리 등록(A-33)·예약 인원 늘리기(A-34) 때 자리를 잡는다. 마감일시·정원은 보지 않고(정원 넘기기 허용, #110), 행사취소된 출발건만 막는다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void occupySeatsByAdmin(Long departureId, int seats) {
        if (isZero(seats)) {
            return;
        }
        Departure departure = lock(departureId);
        if (departure.getStatus() == DepartureStatus.CANCELLED) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        }
        departure.occupy(seats);
    }

    /** 예약이 취소완료·예약불가가 되거나 인원이 줄 때 자리를 푼다. 예약 인원보다 많이 풀면 IllegalStateException. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseSeats(Long departureId, int seats) {
        if (isZero(seats)) {
            return;
        }
        Departure departure = lock(departureId);
        departure.release(seats);
    }

    /**
     * 예약 쪽이 예약 행을 잠그기 전에 출발건을 먼저 잠근다 — 행사취소(A-24)와 같은 출발건 → 예약 순서(#253).
     * 직접 취소·거절(A-31)·환불 등록(A-35)이 부른다. 상태는 보지 않고 잠그기만 한다. 없으면 DEPARTURE_NOT_FOUND.
     * 같은 트랜잭션에서 뒤이어 부르는 {@link #releaseSeats}는 이미 잡은 잠금이라 기다리지 않는다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockDeparture(long departureId) {
        lock(departureId);
    }

    /** seats가 0이면 참, 음수면 IllegalArgumentException. */
    private boolean isZero(int seats) {
        if (seats < 0) {
            throw new IllegalArgumentException("좌석 수는 0 이상이어야 한다: " + seats);
        }
        return seats == 0;
    }

    /** 출발건을 잠가 읽고, 잠근 뒤 DB의 최신 값으로 다시 읽는다. 없으면 DEPARTURE_NOT_FOUND. */
    private Departure lock(Long departureId) {
        Departure departure = departureRepository.findByIdForUpdate(departureId)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND));
        // 같은 트랜잭션이 미리 읽어 둔 엔티티면 옛 reservedPax가 남아 있다(PR #78 리뷰)
        entityManager.refresh(departure);
        return departure;
    }

    /**
     * 손님이 예약할 수 있는 출발건인가: 모객중·출발확정이고, 출발일이 오늘 이후이고, 마감 전이고, 남은 자리가 1 이상(최대 인원이 비면 제한 없음).
     * {@code DepartureRepository.BOOKABLE}의 출발건 조건과 같다. 상품이 보이는지는 보지 않는다 — 예약 쪽이 상품을 먼저 확인한다.
     * 신청 인원만큼 자리가 있는지는 {@link #addSeats}가 본다(DEPARTURE_FULL).
     */
    private boolean isBookable(Departure departure) {
        Instant now = Instant.now(clock);
        LocalDate today = LocalDate.now(clock);
        boolean openStatus = departure.getStatus() == DepartureStatus.OPEN
                || departure.getStatus() == DepartureStatus.GUARANTEED;
        boolean notDeparted = !departure.getDepartureDate().isBefore(today);
        boolean beforeDeadline = departure.getBookingDeadline() != null
                ? now.isBefore(departure.getBookingDeadline())
                : today.isBefore(departure.getDepartureDate());
        boolean hasSeat = departure.hasRoomFor(1);
        return openStatus && notDeparted && beforeDeadline && hasSeat;
    }

    /** 정원을 검사하고 자리를 더한다. 남은 자리가 모자라면 DEPARTURE_FULL. */
    private void addSeats(Departure departure, int seats) {
        if (!departure.hasRoomFor(seats)) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_FULL);
        }
        departure.occupy(seats);
    }
}
