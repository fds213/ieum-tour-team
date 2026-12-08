package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ProductItinerary;

/** A-14 일정 조회·저장 응답의 일차 하나 (docs/api/product.md 「A-14 일정 조회」). */
public record AdminItineraryResponse(
        int dayNo,
        String title,
        String contentHtml,
        String hotel,
        String mealBreakfast,
        String mealLunch,
        String mealDinner) {

    /** 저장된 일차 하나를 응답 모양으로 바꾼다. */
    public static AdminItineraryResponse from(ProductItinerary itinerary) {
        return new AdminItineraryResponse(
                itinerary.getDayNo(),
                itinerary.getTitle(),
                itinerary.getContentHtml(),
                itinerary.getHotel(),
                itinerary.getMealBreakfast(),
                itinerary.getMealLunch(),
                itinerary.getMealDinner());
    }
}
