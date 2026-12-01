package com.ieumtour.product.dto;

/** 상품 상세의 하루 일정 (product.md C-04, 명세의 {@code ProductItinerary}). */
public record ProductItineraryResponse(
        int dayNo,
        String title,
        String contentHtml,
        String hotel,
        String mealBreakfast,
        String mealLunch,
        String mealDinner) {}
