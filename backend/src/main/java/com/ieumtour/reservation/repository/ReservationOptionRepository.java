package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.entity.ReservationOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationOptionRepository extends JpaRepository<ReservationOption, Long> {

    /** 예약에 저장된 옵션 스냅샷을 읽는다. */
    List<ReservationOption> findByReservationIdOrderById(long reservationId);
}
