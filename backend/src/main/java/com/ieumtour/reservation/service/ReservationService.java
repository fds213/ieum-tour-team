package com.ieumtour.reservation.service;

import com.ieumtour.product.entity.Departure;
import com.ieumtour.reservation.dto.ReservationSaveCommand;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationChannel;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.entity.ReservationTraveler;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ReservationService {

    private final ReservationRepository repository;
    private final Clock clock;

    /** 좌석 확보와 가격 계산 뒤 예약·여행자를 저장하고 약관 동의에 쓸 예약 키를 돌려준다. */
    public long saveReservation(ReservationSaveCommand command) {
        if (command.travelers().isEmpty()) {
            throw new IllegalArgumentException("예약에는 여행자가 한 명 이상 필요합니다.");
        }
        Departure departure = repository.findDeparture(command.departureId());
        if (departure == null) {
            throw new IllegalArgumentException("저장할 예약의 출발건이 없습니다.");
        }
        Reservation reservation = new Reservation(command, departure, Instant.now(clock));
        repository.save(reservation, command.travelers().stream()
                .map(traveler -> new ReservationTraveler(reservation, traveler)).toList());
        return reservation.getId();
    }

    /** 약관 동의 기록 뒤 같은 트랜잭션에서 첫 예약 상태 이력을 한 번만 저장한다. */
    public void saveInitialStatusHistory(long reservationId) {
        Reservation reservation = repository.findForHistory(reservationId);
        if (reservation == null || reservation.getChannel() != ReservationChannel.WEB
                || reservation.getStatus() != ReservationStatus.REQUESTED) {
            throw new IllegalStateException("첫 상태 이력을 남길 예약접수 건이 없습니다.");
        }
        if (repository.hasStatusHistory(reservationId)) {
            throw new IllegalStateException("예약 상태 이력이 이미 있습니다.");
        }
        repository.saveHistory(new ReservationStatusHistory(reservation));
    }
}
