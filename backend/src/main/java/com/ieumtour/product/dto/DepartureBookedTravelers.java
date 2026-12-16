package com.ieumtour.product.dto;

/** 출발건 하나의 C-04 예약 인원(#407). 홈페이지 신청인 활성 예약의 성인·아동·유아 합. */
public record DepartureBookedTravelers(long departureId, long travelers) {}
