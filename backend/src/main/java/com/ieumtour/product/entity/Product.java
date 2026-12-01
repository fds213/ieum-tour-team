package com.ieumtour.product.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/**
 * 상품 {@code travel_product} (erd.md 3.2). 일정·그림은 상품에, 날짜·정원·가격은 출발건({@link Departure})에 둔다.
 *
 * <p>지금은 읽기만 한다. 등록·수정(A-11)을 만들 때 값을 바꾸는 메서드를 여기에 더한다 — setter 대신 뜻이 있는 이름으로
 * (예: {@code changeStatus(ProductStatus)}).
 */
@Entity
@Table(name = "travel_product")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "product_code")
    private String productCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(name = "name")
    private String name;

    @Column(name = "summary")
    private String summary;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_type")
    private ProductType productType;

    @Enumerated(EnumType.STRING)
    @Column(name = "region_type")
    private RegionType regionType;

    @Column(name = "country_region")
    private String countryRegion;

    @Column(name = "nights")
    private int nights;

    @Column(name = "days")
    private int days;

    @Column(name = "default_min_pax")
    private int defaultMinPax;

    @Column(name = "default_max_pax")
    private int defaultMaxPax;

    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_type")
    private DepositType depositType;

    /** {@code FIXED}일 때 1인 예약금 */
    @Column(name = "deposit_amount")
    private Long depositAmount;

    /** {@code RATE}일 때 총액의 몇 % */
    @Column(name = "deposit_rate")
    private Integer depositRate;

    /** 잔금은 출발 며칠 전까지 [가정] */
    @Column(name = "balance_due_days")
    private int balanceDueDays;

    @Column(name = "highlights_html")
    private String highlightsHtml;

    @Column(name = "detail_html")
    private String detailHtml;

    @Column(name = "included_html")
    private String includedHtml;

    @Column(name = "excluded_html")
    private String excludedHtml;

    @Column(name = "notice_html")
    private String noticeHtml;

    @Column(name = "cancel_policy_html")
    private String cancelPolicyHtml;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ProductStatus status;

    @Column(name = "visible")
    private boolean visible;

    @Column(name = "display_order")
    private int displayOrder;
}
