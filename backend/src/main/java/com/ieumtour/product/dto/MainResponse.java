package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** 메인(C-01)에 보여 줄 상품 묶음, 곧 출발하는 여행과 공지 요약. */
public record MainResponse(
        List<MainCollection> collections, List<UpcomingDeparture> upcomingDepartures, List<MainNotice> notices) {

    public record MainCollection(long id, String name, List<ProductListItem> products) {}

    public record UpcomingDeparture(
            long departureId,
            long productId,
            String productName,
            String thumbnailUrl,
            int nights,
            int days,
            LocalDate departureDate,
            LocalTime startTime,
            DepartureStatus status,
            Integer remainingPax,
            long adultPrice) {}

    public record MainNotice(long id, String title, boolean pinned, OffsetDateTime createdAt) {}
}
