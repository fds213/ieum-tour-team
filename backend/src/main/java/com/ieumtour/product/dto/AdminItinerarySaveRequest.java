package com.ieumtour.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A-14 일정 저장 요청 (docs/api/product.md 「A-14 일정 저장」). 1일차부터 차례대로 보내고 일차 번호는 보내지 않는다 — 서버가 보낸
 * 순서대로 1부터 매긴다. 빈 목록이면 일정을 모두 지운다. 오류 칸 이름은 {@code days[1].title} 모양이다(번호는 0부터).
 */
public record AdminItinerarySaveRequest(@NotNull List<@NotNull @Valid Day> days) {

    /** 일차 하나. 제목만 필수이고 나머지는 비울 수 있다. */
    public record Day(
            @NotBlank @Size(max = 200) String title,
            String contentHtml,
            @Size(max = 200) String hotel,
            @Size(max = 100) String mealBreakfast,
            @Size(max = 100) String mealLunch,
            @Size(max = 100) String mealDinner) {}
}
