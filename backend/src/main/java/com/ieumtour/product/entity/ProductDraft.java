package com.ieumtour.product.entity;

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
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 등록 전 A-11 기본정보와 그 임시저장으로 등록한 상품의 연결(erd.md 3.23). */
@Entity
@Table(name = "product_draft")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductDraft {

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
    private Integer nights;

    @Column(name = "days")
    private Integer days;

    @Column(name = "default_min_pax")
    private Integer defaultMinPax;

    @Column(name = "default_max_pax")
    private Integer defaultMaxPax;

    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_type")
    private DepositType depositType;

    @Column(name = "deposit_amount")
    private Long depositAmount;

    @Column(name = "deposit_rate")
    private Integer depositRate;

    @Column(name = "balance_due_days")
    private Integer balanceDueDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ProductStatus status;

    @Column(name = "visible")
    private Boolean visible;

    @Column(name = "display_order")
    private Integer displayOrder;

    @Column(name = "product_id")
    private Long productId;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 새 임시저장과 작성 기록을 만든다. */
    public static ProductDraft create(BasicInfo info, long adminId, Instant savedAt) {
        ProductDraft draft = new ProductDraft();
        draft.createdAt = savedAt;
        draft.createdBy = adminId;
        draft.overwrite(info, adminId, savedAt);
        return draft;
    }

    /** 기본정보를 통째로 덮어쓰고, 같은 내용으로 저장해도 수정 시각을 기록한다. */
    public void overwrite(BasicInfo info, long adminId, Instant savedAt) {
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
        this.status = info.status();
        this.visible = info.visible();
        this.displayOrder = info.displayOrder();
        this.updatedAt = savedAt;
        this.updatedBy = adminId;
    }

    /** 행을 잠근 상품 등록 트랜잭션에서 새로 만든 상품 번호를 연결한다. */
    public void linkProduct(long productId) {
        this.productId = productId;
    }

    /** 처음 저장과 덮어쓰기에서 함께 쓰는, 비워 둘 수 있는 기본정보. */
    @Builder
    public record BasicInfo(
            String productCode,
            Category category,
            String name,
            String summary,
            ProductType productType,
            RegionType regionType,
            String countryRegion,
            Integer nights,
            Integer days,
            Integer defaultMinPax,
            Integer defaultMaxPax,
            DepositType depositType,
            Long depositAmount,
            Integer depositRate,
            Integer balanceDueDays,
            ProductStatus status,
            Boolean visible,
            Integer displayOrder) {}
}
