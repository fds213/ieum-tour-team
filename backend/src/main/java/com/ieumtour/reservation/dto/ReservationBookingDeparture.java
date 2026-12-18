package com.ieumtour.reservation.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.ieumtour.product.dto.BookingDeparture;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentPlan;
import java.util.List;

/** C-10 신청서용 출발건. 상품 영역의 칸과 예약 결제 칸을 같은 단계로 응답한다. */
public record ReservationBookingDeparture(
        @JsonUnwrapped BookingDeparture departure,
        List<PaymentPlan> paymentPlans,
        List<PaymentMethod> paymentMethods,
        Long paymentLimitAmount) {}
