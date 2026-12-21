package com.ieumtour.reservation.repository;

import com.ieumtour.reservation.dto.ReservationOptionResponse;
import com.ieumtour.reservation.entity.ReservationOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReservationOptionRepository extends JpaRepository<ReservationOption, Long> {

    /** 고객과 관리자 상세에 필요한 스냅샷 칸만 읽는다. */
    @Query("""
            select new com.ieumtour.reservation.dto.ReservationOptionResponse(o.name, o.qty, o.price, o.price * o.qty)
            from ReservationOption o where o.reservationId = :reservationId order by o.id
            """)
    List<ReservationOptionResponse> findDetailOptions(long reservationId);
}
