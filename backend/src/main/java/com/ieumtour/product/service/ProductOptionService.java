package com.ieumtour.product.service;

import static com.ieumtour.product.entity.ProductOptionType.SINGLE_ROOM;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.AdminSingleRoomOption;
import com.ieumtour.product.dto.AdminSingleRoomOptionRequest;
import com.ieumtour.product.dto.SingleRoomOption;
import com.ieumtour.product.entity.Product;
import com.ieumtour.product.entity.ProductOption;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.repository.ProductOptionRepository;
import com.ieumtour.product.repository.ProductRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A-15 옵션 관리와 C-04·C-10에서 사용할 1인실 공개 조회. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductOptionService {

    private final ProductRepository productRepository;
    private final ProductOptionRepository optionRepository;
    private final Clock clock;

    /** 상품의 공개 옵션을 조회한다. 상품 자체의 공개 여부는 호출한 쪽에서 확인한다. */
    public Optional<SingleRoomOption> findSingleRoomOption(long productId) {
        return optionRepository.findByProductIdAndOptionTypeAndVisibleTrue(productId, SINGLE_ROOM)
                .map(option -> new SingleRoomOption(option.getId(), option.getName(), option.getPrice()));
    }

    /** 상품이 있으면 숨긴 옵션도 가져온다. 설정한 적이 없으면 null이다. */
    public AdminSingleRoomOption getAdminSingleRoomOption(long productId) {
        validateProductId(productId);
        if (!productRepository.existsById(productId)) {
            throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
        }
        return optionRepository.findByProductIdAndOptionType(productId, SINGLE_ROOM)
                .map(ProductOptionService::toAdminResponse)
                .orElse(null);
    }

    /** 상품 행을 잠가 보관 여부를 확인하고, 동시 저장도 한 옵션 행에 반영한다. */
    @Transactional
    public AdminSingleRoomOption saveSingleRoomOption(long productId, AdminSingleRoomOptionRequest request, long adminId) {
        validateProductId(productId);
        String name = request.name().strip();
        if (name.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))
                || name.codePointCount(0, name.length()) > 50) {
            throw BusinessException.invalidField("name", "1인실 옵션 이름은 1~50자로 입력해 주세요.");
        }
        long price = request.price().longValueExact();
        boolean visible = request.visible();
        Product product = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND));
        if (product.getStatus() == ProductStatus.ARCHIVED) {
            throw new BusinessException(ProductErrorCode.PRODUCT_INVALID_STATUS);
        }

        ProductOption option = optionRepository.findByProductIdAndOptionType(productId, SINGLE_ROOM).orElse(null);
        if (option == null) {
            option = optionRepository.save(ProductOption.createSingleRoom(product, name, price, visible, adminId));
        } else {
            option.update(name, price, visible, adminId);
        }
        productRepository.markUpdated(productId, adminId, clock.instant());
        return toAdminResponse(option);
    }

    /** 관리자 API의 상품 번호는 양의 정수다. */
    private static void validateProductId(long productId) {
        if (productId <= 0) {
            throw BusinessException.invalidField("id", "상품 번호는 1 이상이어야 합니다.");
        }
    }

    /** 저장된 옵션을 관리자 화면 응답으로 바꾼다. */
    private static AdminSingleRoomOption toAdminResponse(ProductOption option) {
        return new AdminSingleRoomOption(option.getId(), option.getName(), option.getPrice(), option.isVisible());
    }
}
