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
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 상품 {@code travel_product} (erd.md 3.2). 일정·그림은 상품에, 날짜·정원·가격은 출발건({@link Departure})에 둔다.
 *
 * <p>기본정보(A-11)는 등록·수정할 때 한 번에 채운다.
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

    /** 비우면(null) 인원 제한 없음 — 이 상품으로 출발건을 만들 때 최대 인원도 빈 채로 채운다(#95). */
    @Column(name = "default_max_pax")
    private Integer defaultMaxPax;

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

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 처음 저장할 판매상태와 작성자를 넣어 상품을 만든다. */
    public static Product register(BasicInfo info, ProductStatus status, Long adminId) {
        Product product = new Product();
        product.status = status;
        product.createdBy = adminId;
        product.updateBasicInfo(info, adminId);
        return product;
    }

    /** A-11 기본정보와 수정자를 갱신한다. */
    public void updateBasicInfo(BasicInfo info, Long adminId) {
        this.productCode = info.productCode();
        this.category = info.category();
        this.name = info.name();
        this.summary = info.summary();
        this.productType = info.productType();
        this.regionType = info.regionType();
        this.countryRegion = info.countryRegion();
        this.nights = info.nights();
        this.days = info.days();
        this.defaultMinPax = info.defaultMinPax();
        this.defaultMaxPax = info.defaultMaxPax();
        this.depositType = info.depositType();
        this.depositAmount = info.depositAmount();
        this.depositRate = info.depositRate();
        this.balanceDueDays = info.balanceDueDays();
        this.visible = info.visible();
        this.displayOrder = info.displayOrder();
        this.updatedBy = adminId;
    }

    /** 등록과 수정에서 함께 받는 상품 기본정보. */
    @Builder
    public record BasicInfo(
            String productCode,
            Category category,
            String name,
            String summary,
            ProductType productType,
            RegionType regionType,
            String countryRegion,
            int nights,
            int days,
            int defaultMinPax,
            Integer defaultMaxPax,
            DepositType depositType,
            Long depositAmount,
            Integer depositRate,
            int balanceDueDays,
            boolean visible,
            int displayOrder) {}
}
