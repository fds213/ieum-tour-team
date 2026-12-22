package com.ieumtour.product.dto;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import java.time.LocalDate;

/** 명단 파일(A-25)용 조회 한 줄. reservationId는 일행을 구별할 때만 쓴다. */
public record DepartureRosterFileRow(
        long reservationId, ReservationStatus status, String name, AgeType ageType, LocalDate birthDate,
        Gender gender, String phone, String bookerName, String bookerPhone, String customerRequest,
        Integer singleRoomQty) {}
