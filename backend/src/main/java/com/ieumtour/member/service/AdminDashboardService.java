package com.ieumtour.member.service;

import static com.ieumtour.reservation.entity.ReservationStatus.CANCEL_REQUESTED;
import static com.ieumtour.reservation.entity.ReservationStatus.CONFIRMED;
import static com.ieumtour.reservation.entity.ReservationStatus.REQUESTED;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.member.dto.AdminDashboardResponse;
import com.ieumtour.member.repository.AdminDashboardRepository;
import com.ieumtour.product.entity.DepartureStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminDashboardService {

    private static final Limit FIRST_TEN = Limit.of(10);
    private final AdminDashboardRepository repository;

    /** 조회 도중 예약 처리가 끝나더라도 카드와 목록은 같은 시점의 데이터를 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminDashboardResponse readDashboard(Instant asOf) {
        LocalDate today = LocalDate.ofInstant(asOf, KoreaTime.ZONE);
        var cards = repository.cards(asOf, midnight(today), midnight(today.plusDays(1)), midnight(today.plusDays(8)),
                REQUESTED, CANCEL_REQUESTED, List.of(REQUESTED, CONFIRMED));
        return new AdminDashboardResponse(KoreaTime.toApi(asOf),
                cards.getRequestedCount(), KoreaTime.toApi(cards.getOldestRequestedAt()), cards.getTodayCount(),
                cards.getOverdueDepositCount(), cards.getBalanceDueSoonCount(),
                cards.getCancelRequestedCount(), KoreaTime.toApi(cards.getOldestCancelRequestedAt()),
                cards.getRefundPendingCount(), repository.requests(REQUESTED, FIRST_TEN),
                repository.departures(today, today.plusDays(30),
                        List.of(DepartureStatus.CANCELLED, DepartureStatus.DEPARTED), FIRST_TEN));
    }

    /** 한국 날짜 경계를 DB의 일시와 비교한다. */
    private static Instant midnight(LocalDate day) {
        return day.atStartOfDay(KoreaTime.ZONE).toInstant();
    }
}
