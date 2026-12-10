package com.ieumtour.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.product.dto.ProductBasicInfoRequest;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import com.ieumtour.product.service.AdminProductService;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.product.service.ProductService;
import com.ieumtour.support.TestcontainersConfig;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfig.class)
@Transactional
class AdminProductCreateTest {

    @Autowired
    private AdminProductService adminProductService;

    @Autowired
    private ProductService productService;

    @Autowired
    private JdbcTemplate jdbc;

    private Long adminId;
    private Long categoryId;

    /** 상품 작성자 외래 키와 카테고리 참조를 확인할 수 있는 시험 데이터를 만든다. */
    @BeforeEach
    void setUp() {
        adminId = jdbc.queryForObject("""
                insert into admin_user (login_id, password_hash, name, role, status)
                values ('product-test', '$2a$04$' || repeat('A', 53), '상품 시험 관리자', 'SUPER', 'ACTIVE')
                returning id
                """, Long.class);
        categoryId = jdbc.queryForObject(
                "insert into category (name) values ('제주') returning id", Long.class);
    }

    @Test
    @DisplayName("판매중·노출 상품을 등록하면 작성자와 노출순서가 저장되고 고객 상세에서 열린다")
    void createVisibleProduct() {
        var saved = adminProductService.create(request("JJ-NEW-001", categoryId, 20, 100_000L, null), adminId);

        assertThat(saved.id()).isPositive();
        assertThat(saved.productCode()).isEqualTo("JJ-NEW-001");
        assertThat(saved.status()).isEqualTo(ProductStatus.ON_SALE);
        assertThat(saved.visible()).isTrue();
        assertThat(productService.getProduct(saved.id()).name()).isEqualTo(saved.name());
        assertThat(jdbc.queryForObject("select display_order from travel_product where id = ?", Integer.class, saved.id()))
                .isZero();
        assertThat(jdbc.queryForObject("select created_by from travel_product where id = ?", Long.class, saved.id()))
                .isEqualTo(adminId);
        assertThat(jdbc.queryForObject("select updated_by from travel_product where id = ?", Long.class, saved.id()))
                .isEqualTo(adminId);
    }

    @Test
    @DisplayName("DB에서 같은 상품코드를 거절하면 상품코드 중복 오류로 바꾼다")
    void duplicateProductCode() {
        var input = request("JJ-NEW-002", categoryId, 20, 100_000L, null);
        adminProductService.create(input, adminId);

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> adminProductService.create(input, adminId))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(ProductErrorCode.PRODUCT_CODE_DUPLICATE));
    }

    @Test
    @DisplayName("빈 상품코드는 서비스 입력값 검증에서 거절한다")
    void blankProductCode() {
        assertThatExceptionOfType(ConstraintViolationException.class)
                .isThrownBy(() -> adminProductService.create(request(" ", categoryId, 20, 100_000L, null), adminId))
                .satisfies(error -> assertThat(error.getConstraintViolations())
                        .anySatisfy(violation -> assertThat(violation.getPropertyPath().toString()).endsWith("productCode")));
    }

    @Test
    @DisplayName("존재하지 않는 카테고리는 입력 오류로 거절한다")
    void missingCategory() {
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> adminProductService.create(request("JJ-NEW-003", Long.MAX_VALUE, 20, 100_000L, null), adminId))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("최대 인원이 최소 인원보다 작으면 입력 오류로 거절한다")
    void reversedPaxRange() {
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> adminProductService.create(request("JJ-NEW-004", categoryId, 5, 100_000L, null), adminId))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("정액 예약금과 비율이 함께 오면 입력 오류로 거절한다")
    void mixedDeposit() {
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> adminProductService.create(request("JJ-NEW-005", categoryId, 20, 100_000L, 20), adminId))
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
    }

    /** 제주 2박 3일 상품의 등록 요청을 만든다. */
    private static ProductBasicInfoRequest request(
            String code, Long categoryId, int maxPax, Long depositAmount, Integer depositRate) {
        return new ProductBasicInfoRequest(code, "제주 오름 3일", null, categoryId, ProductType.PACKAGE,
                RegionType.DOMESTIC, "제주 동부", 2, 3, 6, maxPax, DepositType.FIXED, depositAmount, depositRate,
                14, ProductStatus.ON_SALE, true, null, null);
    }
}
