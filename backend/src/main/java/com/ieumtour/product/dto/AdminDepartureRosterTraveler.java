package com.ieumtour.product.dto;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import java.time.LocalDate;

/** A-23 인쇄 명단의 여행자 한 줄. 휴대폰·이메일은 넣지 않는다. */
public record AdminDepartureRosterTraveler(
        long reservationId, String reservationNo, String name, AgeType ageType, LocalDate birthDate, Gender gender) {}
