package com.ieumtour.reservation.service;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.AdminReservationListItem;
import com.ieumtour.reservation.dto.AdminReservationSearchCondition;
import com.ieumtour.reservation.repository.AdminReservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReservationService {

    private final AdminReservationRepository repository;

    /** 목록에서 필요한 값과 가린 연락처를 담아 돌려준다. */
    public Page<AdminReservationListItem> getReservations(AdminReservationSearchCondition condition, Pageable pageable) {
        return repository.findList(condition, pageable).map(row -> new AdminReservationListItem(
                row.id(), row.reservationNo(), KoreaTime.toApi(row.requestedAt()), row.productName(), row.departureDate(),
                row.bookerName(), maskPhone(row.bookerPhone()), row.paxAdult(), row.paxChild(), row.paxInfant(),
                row.totalAmount(), row.status(), row.paymentStatus(), row.channel()));
    }

    /** DB에 저장된 10~11자리 휴대폰 번호에서 앞 3자리와 뒤 4자리만 보인다. */
    private static String maskPhone(String phone) {
        return phone.substring(0, 3) + "-****-" + phone.substring(phone.length() - 4);
    }
}
