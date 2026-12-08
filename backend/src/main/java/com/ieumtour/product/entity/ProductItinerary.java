package com.ieumtour.product.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 일차별 일정 {@code product_itinerary} (erd.md 3.4). 일정은 상품에 속한다. */
@Entity
@Table(name = "product_itinerary")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductItinerary extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @Column(name = "day_no")
    private int dayNo;

    @Column(name = "title")
    private String title;

    @Column(name = "content_html")
    private String contentHtml;

    @Column(name = "hotel")
    private String hotel;

    @Column(name = "meal_breakfast")
    private String mealBreakfast;

    @Column(name = "meal_lunch")
    private String mealLunch;

    @Column(name = "meal_dinner")
    private String mealDinner;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 일차 하나를 만든다(A-14 저장 — 일정은 통째로 바꾸므로 고치지 않고 새로 만든다). 저장한 관리자가 작성자·수정자다. */
    public static ProductItinerary create(Product product, int dayNo, Content content, Long adminId) {
        ProductItinerary itinerary = new ProductItinerary();
        itinerary.product = product;
        itinerary.dayNo = dayNo;
        itinerary.title = content.title();
        itinerary.contentHtml = content.contentHtml();
        itinerary.hotel = content.hotel();
        itinerary.mealBreakfast = content.mealBreakfast();
        itinerary.mealLunch = content.mealLunch();
        itinerary.mealDinner = content.mealDinner();
        itinerary.createdBy = adminId;
        itinerary.updatedBy = adminId;
        return itinerary;
    }

    /** 일차 하나의 내용(일차 번호 빼고). 값은 Service가 다듬어(앞뒤 빈칸 지우기·HTML 거르기) 넣는다. */
    public record Content(
            String title, String contentHtml, String hotel, String mealBreakfast, String mealLunch, String mealDinner) {}
}
