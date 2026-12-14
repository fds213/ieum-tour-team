package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.dto.AdminDepartureReservationItem;
import com.ieumtour.product.dto.AdminDepartureRoster;
import com.ieumtour.product.dto.AdminDepartureRosterTraveler;
import com.ieumtour.product.dto.DepartureReservationRow;
import com.ieumtour.product.dto.DepartureReservationTotals;
import com.ieumtour.product.dto.ReservationPaidTotals;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.repository.DepartureRosterRepository;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.ReservationStatus;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 출발건 상세·명단(A-23)의 읽기 전용 조회. 예약 쪽 표를 읽기만 하고 예약 Service는 부르지 않는다.
 * 명세: docs/api/product.md 「A-23 출발건 명단·합계」·「A-23 출발건 예약 목록」.
 *
 * <p>메서드마다 조회를 여러 번 나눠 하므로 REPEATABLE_READ로 한 시점의 자료만 읽는다. 기본(READ_COMMITTED)이면
 * 명단을 읽은 뒤 다른 관리자가 예약을 취소하거나 입금을 넣었을 때 뒤쪽 합계에만 반영되어 한 응답의 숫자가 어긋난다.
 * 읽기만 하므로 PostgreSQL에서 직렬화 실패는 나지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminDepartureRosterService {

    /** 명단·합계에서 빼는 예약상태(user-flow.md 4.1). */
    static final Set<ReservationStatus> INACTIVE = EnumSet.of(ReservationStatus.CANCELLED, ReservationStatus.REJECTED);

    private final DepartureRepository departureRepository;
    private final DepartureRosterRepository rosterRepository;

    /** 활성 예약의 여행자 전체와 출발건 전체의 활성 예약 합계. */
    public AdminDepartureRoster getRoster(long departureId) {
        requireDeparture(departureId);
        List<AdminDepartureRosterTraveler> travelers = rosterRepository.findTravelers(departureId, INACTIVE);
        DepartureReservationTotals totals = rosterRepository.sumActive(departureId, INACTIVE);
        ReservationPaidTotals paid = rosterRepository.sumPaidActive(departureId, INACTIVE, Payment.Type.EXTRA);
        AdminDepartureRoster.Summary summary = new AdminDepartureRoster.Summary(totals.reservationCount(),
                travelers.size(), totals.totalAmount(), paid.paidAmount(), paid.extraPaidAmount());
        return new AdminDepartureRoster(departureId, travelers, summary);
    }

    /** 이 출발건의 예약(취소·거절 포함)을 신청 시각 → 번호 순으로 한 쪽. */
    public Page<AdminDepartureReservationItem> getReservations(long departureId, int page, int size) {
        requireDeparture(departureId);
        Page<DepartureReservationRow> reservations = rosterRepository.findReservations(departureId, PageRequest.of(page, size));
        List<Long> ids = reservations.map(DepartureReservationRow::id).getContent();
        Map<Long, ReservationPaidTotals> paid = ids.isEmpty() ? Map.of()
                : rosterRepository.sumPaidByReservation(ids, Payment.Type.EXTRA).stream()
                        .collect(Collectors.toMap(ReservationPaidTotals::reservationId, Function.identity()));
        return reservations.map(r -> toItem(r, paid.get(r.id())));
    }

    /** 예약 한 줄. 입금이 없으면(paid가 null) 0원. */
    private static AdminDepartureReservationItem toItem(DepartureReservationRow r, ReservationPaidTotals paid) {
        return new AdminDepartureReservationItem(
                r.id(), r.reservationNo(), KoreaTime.toApi(r.requestedAt()), r.bookerName(),
                maskPhone(r.bookerPhone()), r.paxAdult(), r.paxChild(), r.paxInfant(),
                r.status(), r.paymentStatus(), r.totalAmount(),
                paid == null ? 0 : paid.paidAmount(), paid == null ? 0 : paid.extraPaidAmount());
    }

    /** 출발건이 없으면 404 DEPARTURE_NOT_FOUND. */
    private void requireDeparture(long departureId) {
        if (!departureRepository.existsById(departureId)) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_NOT_FOUND);
        }
    }

    /** A-30과 같은 모양으로 앞 3자리와 뒤 4자리만 보인다(예약 쪽 maskPhone은 private이라 같은 규칙을 둔다). */
    private static String maskPhone(String phone) {
        return phone.substring(0, 3) + "-****-" + phone.substring(phone.length() - 4);
    }
}
