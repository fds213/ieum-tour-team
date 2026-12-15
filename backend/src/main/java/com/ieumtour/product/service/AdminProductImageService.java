package com.ieumtour.product.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.storage.FileStorage;
import com.ieumtour.product.dto.AdminProductImageRequest;
import com.ieumtour.product.dto.AdminProductImageResponse;
import com.ieumtour.product.entity.ImageType;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductImage;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.repository.ProductImageRepository;
import com.ieumtour.product.repository.ProductRepository;
import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminProductImageService {
    private static final int MAX_GALLERY = 30;
    private final ProductRepository products;
    private final ProductImageRepository images;
    private final FileStorage storage;
    private final TransactionTemplate transaction;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 보관 상품의 사진도 조회할 수 있다. */
    @Transactional(readOnly = true)
    public List<AdminProductImageResponse> list(long id) {
        if (!products.existsById(id)) throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
        return result(id);
    }

    /** 파일을 먼저 저장하고, DB 작업이나 커밋이 실패하면 방금 만든 파일만 정리한다. */
    @Transactional(propagation = Propagation.NEVER)
    public List<AdminProductImageResponse> upload(long id, List<MultipartFile> files, long adminId) throws IOException {
        if (files.size() != 1) throw BusinessException.invalidField("file", "사진은 한 장씩 올려 주세요.");
        MultipartFile file = files.getFirst();
        if (file.getSize() > 10 * 1024 * 1024) throw new BusinessException(CommonErrorCode.FILE_TOO_LARGE);
        String name = storage.save(file.getInputStream(), file.getOriginalFilename());
        try {
            return transaction.execute(status -> {
                Product product = lock(id, adminId);
                List<ProductImage> current = images.findForDetail(id);
                boolean first = current.stream().noneMatch(i -> i.getImageType() == ImageType.THUMBNAIL);
                var gallery = current.stream().filter(i -> i.getImageType() == ImageType.GALLERY).toList();
                if (!first) checkLimit(gallery.size() + 1);
                int last = gallery.isEmpty() ? 0 : gallery.getLast().getDisplayOrder();
                images.save(ProductImage.create(product, storage.url(name),
                        first ? ImageType.THUMBNAIL : ImageType.GALLERY, first ? 1 : last + 1, adminId));
                return result(id);
            });
        } catch (RuntimeException | Error e) {
            removeFile(name);
            throw e;
        }
    }

    /** 상품을 잠근 뒤 편집 시작 때와 같은지 확인하고, 저장할 번호를 하나씩 뺀다. */
    @Transactional
    public List<AdminProductImageResponse> save(long id, AdminProductImageRequest request, long adminId) {
        lock(id, adminId);
        if (request.base() == null || request.images() == null) throw invalidList();
        var current = images.findForDetail(id);
        var base = current.stream().map(i -> new AdminProductImageRequest.Item(
                i.getId(), i.getImageType(), i.getAltText())).toList();
        if (!base.equals(request.base())) throw new BusinessException(ProductErrorCode.PRODUCT_IMAGES_CHANGED);
        var remaining = new HashMap<Long, ProductImage>();
        current.forEach(image -> remaining.put(image.getId(), image));
        int covers = 0, gallery = 0;
        for (var item : request.images()) {
            ProductImage image = item == null ? null : remaining.remove(item.id());
            if (image == null) throw invalidList();
            if (item.imageType() == null) throw BusinessException.invalidField("images", "사진 종류를 선택해 주세요.");
            int order = item.imageType() == ImageType.THUMBNAIL ? ++covers : ++gallery;
            if (covers > 1) throw BusinessException.invalidField("images", "대표 사진은 한 장만 지정해 주세요.");
            checkLimit(gallery);
            String text = item.altText() == null ? "" : item.altText().strip();
            if (text.codePointCount(0, text.length()) > 200 || text.indexOf(0) >= 0) {
                throw BusinessException.invalidField("images", "대체 글은 200자까지 입력해 주세요.");
            }
            image.arrange(item.imageType(), order, text.isEmpty() ? null : text, adminId);
        }
        if (!remaining.isEmpty()) throw invalidList();
        return result(id);
    }

    /** 이 상품에 연결된 사진만 지운다. 예시 그림은 파일을 지우지 않는다. */
    @Transactional
    public List<AdminProductImageResponse> delete(long id, long imageId, long adminId) {
        lock(id, adminId);
        ProductImage image = images.findForDetail(id).stream().filter(i -> i.getId() == imageId).findFirst()
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_IMAGE_NOT_FOUND));
        images.delete(image);
        String url = image.getFileUrl();
        if (url.startsWith("/files/")) events.publishEvent(new Removed(url.substring("/files/".length())));
        return result(id);
    }

    private record Removed(String name) {}

    /** 행을 지운 트랜잭션이 되돌려지면 실행되지 않는다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterDelete(Removed event) {
        removeFile(event.name());
    }

    /** 파일 정리에 실패해도 원래 오류나 커밋 결과를 바꾸지 않는다. */
    private void removeFile(String name) {
        try {
            storage.delete(name);
        } catch (RuntimeException e) {
            log.warn("상품 사진 파일을 지우지 못했습니다. 저장 이름 {}", name, e);
        }
    }

    /** 사진 목록을 읽기 전에 상품을 잠그고 보관 여부를 확인한다. 수정 기록도 같은 트랜잭션에 남긴다. */
    private Product lock(long id, long adminId) {
        Product product = products.findForImageUpdate(id)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND));
        if (product.getStatus() == ProductStatus.ARCHIVED) {
            throw new BusinessException(ProductErrorCode.PRODUCT_INVALID_STATUS);
        }
        products.markUpdated(id, adminId, clock.instant());
        return product;
    }

    /** 고객 상세와 같은 순서로 읽는다. */
    private List<AdminProductImageResponse> result(long id) {
        return images.findForDetail(id).stream().map(AdminProductImageResponse::from).toList();
    }

    /** 대표를 제외한 상세 사진 수만 센다. */
    private static void checkLimit(long count) {
        if (count > MAX_GALLERY) throw BusinessException.invalidField("images", "상세 사진은 30장까지 올릴 수 있습니다.");
    }

    /** 원본과 저장할 사진 목록이 모두 필요하다. */
    private static BusinessException invalidList() {
        return BusinessException.invalidField("images", "원본과 저장할 목록에 사진을 한 번씩 모두 넣어 주세요.");
    }
}
