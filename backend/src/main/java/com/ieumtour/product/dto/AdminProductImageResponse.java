package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ImageType;
import com.ieumtour.product.entity.ProductImage;

/** A-13 편집용 사진 한 장. */
public record AdminProductImageResponse(long id, ImageType imageType, String fileUrl, String altText, int displayOrder) {
    /** 배치 저장과 삭제에 쓸 사진 번호도 함께 보낸다. */
    public static AdminProductImageResponse from(ProductImage image) {
        return new AdminProductImageResponse(image.getId(), image.getImageType(), image.getFileUrl(),
                image.getAltText(), image.getDisplayOrder());
    }
}
