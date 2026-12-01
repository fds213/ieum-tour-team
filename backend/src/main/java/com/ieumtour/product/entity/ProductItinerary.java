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
}
