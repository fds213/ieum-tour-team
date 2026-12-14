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

/** 상품 이미지 {@code product_image} (erd.md 3.3). */
@Entity
@Table(name = "product_image")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductImage extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @Enumerated(EnumType.STRING)
    @Column(name = "image_type")
    private ImageType imageType;

    @Column(name = "file_url")
    private String fileUrl;

    @Column(name = "alt_text")
    private String altText;

    @Column(name = "display_order")
    private int displayOrder;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 한 파일을 한 상품에만 연결한다. */
    public static ProductImage create(Product product, String url, ImageType type, int order, long adminId) {
        ProductImage image = new ProductImage();
        image.product = product;
        image.fileUrl = url;
        image.createdBy = adminId;
        image.arrange(type, order, null, adminId);
        return image;
    }

    /** 파일과 상품은 그대로 두고 표시 정보만 바꾼다. */
    public void arrange(ImageType type, int order, String text, long adminId) {
        imageType = type;
        displayOrder = order;
        altText = text;
        updatedBy = adminId;
    }
}
