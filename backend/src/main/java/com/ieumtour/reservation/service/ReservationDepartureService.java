package com.ieumtour.reservation.service;

import com.ieumtour.content.service.SiteSettingService;
import com.ieumtour.product.dto.BookingDeparture;
import com.ieumtour.product.entity.RegionType;
import com.ieumtour.product.service.DepartureService;
import com.ieumtour.reservation.dto.ReservationBookingDeparture;
import com.ieumtour.reservation.entity.PaymentPlan;
import java.time.Clock;
import java.util.List;
import java.util.OptionalLong;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReservationDepartureService {

    private final DepartureService departureService;
    private final SiteSettingService siteSettingService;
    private final Clock clock;
    private final ReservationPaymentMethods methods;

    /** 신청서용 출발건에 결제 가능 방식과 국내 전액 결제 기준 금액을 더한다. */
    public ReservationBookingDeparture getBookingDeparture(long id) {
        BookingDeparture departure = departureService.getBookingDeparture(id);
        boolean depositAvailable = ReservationPaymentRule.canPayByDeposit(
                clock.instant(), departure.departureDate(), departure.balanceDueDays(),
                siteSettingService.getUnpaidReleaseDays());
        List<PaymentPlan> paymentPlans = depositAvailable
                ? List.of(PaymentPlan.FULL, PaymentPlan.DEPOSIT)
                : List.of(PaymentPlan.FULL);
        OptionalLong limit = departure.regionType() == RegionType.DOMESTIC
                ? siteSettingService.getDomesticFullPaymentLimitAmount()
                : OptionalLong.empty();
        return new ReservationBookingDeparture(departure, paymentPlans, methods.offered(),
                limit.isPresent() ? limit.getAsLong() : null);
    }
}
