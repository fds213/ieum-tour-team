package com.ieumtour.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.BookingDeparture;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import com.ieumtour.product.service.DepartureService;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;

/**
 * 예약 신청서용 출발건 하나(#115). 데이터는 {@code product/fixtures.sql}, 시계는 2026-12-01 12:00 한국 시간.
 */
@SpringBootTest
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/product/fixtures.sql", executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = "/product/cleanup.sql", executionPhase = AFTER_TEST_CLASS)
class DepartureServiceTest {

    @Autowired
    DepartureService departureService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("보이는 출발건은 출발건 칸과 상품 칸을 함께 돌려준다 — 가격은 성인·아동·유아 순, 대표 이미지는 노출순서 첫 장")
    void mapsDepartureAndProduct() {
        BookingDeparture result = departureService.getBookingDeparture(1011);

        assertThat(result.id()).isEqualTo(1011);
        assertThat(result.departureDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(result.returnDate()).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(result.departurePlace()).isEqualTo("김포");
        assertThat(result.flightInfo()).isEqualTo("가는 편 07:30 김포 출발");
        assertThat(result.status()).isEqualTo(DepartureStatus.OPEN);
        assertThat(result.remainingPax()).isEqualTo(15);
        assertThat(result.bookable()).isTrue();
        assertThat(result.prices()).extracting(price -> price.ageType())
                .containsExactly(AgeType.ADULT, AgeType.CHILD, AgeType.INFANT);
        assertThat(result.prices().get(0).price()).isEqualTo(500000);

        assertThat(result.productId()).isEqualTo(101);
        assertThat(result.productName()).isEqualTo("제주 오름 3일");
        assertThat(result.productType()).isEqualTo(ProductType.PACKAGE);
        assertThat(result.thumbnailUrl()).isEqualTo("https://cdn.test/101/t1.jpg");
        assertThat(result.regionType()).isEqualTo(RegionType.DOMESTIC);
        assertThat(result.nights()).isEqualTo(2);
        assertThat(result.days()).isEqualTo(3);
        assertThat(result.depositType()).isEqualTo(DepositType.FIXED);
        assertThat(result.depositAmount()).isEqualTo(100000);
        assertThat(result.depositRate()).isNull();
        assertThat(result.singleRoomOption()).isNull();   // 옵션을 설정하지 않은 상품
    }

    @Test
    @DisplayName("1인실 옵션을 노출하면 신청서용 출발건에 옵션 번호·이름·추가요금이 오고, 노출을 끄면 null이다(#141)")
    void singleRoomOption() {
        try {
            jdbcTemplate.update("insert into product_option (id, product_id, option_type, name, price, visible)"
                    + " values (9101, 101, 'SINGLE_ROOM', '1인실 추가', 50000, true)");
            BookingDeparture shown = departureService.getBookingDeparture(1011);
            assertThat(shown.singleRoomOption().optionId()).isEqualTo(9101);
            assertThat(shown.singleRoomOption().name()).isEqualTo("1인실 추가");
            assertThat(shown.singleRoomOption().price()).isEqualTo(50000);

            jdbcTemplate.update("update product_option set visible = false where id = 9101");
            assertThat(departureService.getBookingDeparture(1011).singleRoomOption()).isNull();
        } finally {
            jdbcTemplate.update("delete from product_option where id = 9101");
        }
    }

    @Test
    @DisplayName("마감일시는 +09:00을 붙이고, 대표 이미지가 없으면 null이다")
    void deadlineAndNoThumbnail() {
        assertThat(departureService.getBookingDeparture(1017).bookingDeadline())
                .isEqualTo(OffsetDateTime.parse("2027-01-05T18:00:00+09:00"));
        assertThat(departureService.getBookingDeparture(1021).thumbnailUrl()).isNull();
    }

    @Test
    @DisplayName("예약할 수 없는 보이는 출발건(정원 참·마감 지남·예약마감·오늘 출발)도 bookable=false로 돌려준다")
    void notBookableButVisible() {
        for (long id : new long[] {1014, 1010, 1015, 1013, 1001}) {
            assertThat(departureService.getBookingDeparture(id).bookable()).as("출발건 %d", id).isFalse();
        }
        assertThat(departureService.getBookingDeparture(1010).remainingPax()).isZero();   // 정원 넘김도 0
    }

    @Test
    @DisplayName("없거나 보이지 않는 출발건(준비중·지난 출발·준비중 상품)은 DEPARTURE_NOT_FOUND")
    void notVisible() {
        for (long id : new long[] {9999, 1018, 1016, 1051}) {
            assertThatThrownBy(() -> departureService.getBookingDeparture(id)).as("출발건 %d", id)
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ProductErrorCode.DEPARTURE_NOT_FOUND));
        }
    }

    @Test
    @DisplayName("상품을 숨기면 그 출발건도 DEPARTURE_NOT_FOUND, 행사취소도 같다")
    void hiddenProductOrCancelled() {
        try {
            jdbcTemplate.update("update travel_product set visible = false where id = 101");
            assertThatThrownBy(() -> departureService.getBookingDeparture(1011))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ProductErrorCode.DEPARTURE_NOT_FOUND));
        } finally {
            jdbcTemplate.update("update travel_product set visible = true where id = 101");
        }
        try {
            jdbcTemplate.update("update travel_departure set status = 'CANCELLED' where id = 1012");
            assertThatThrownBy(() -> departureService.getBookingDeparture(1012))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ProductErrorCode.DEPARTURE_NOT_FOUND));
        } finally {
            jdbcTemplate.update("update travel_departure set status = 'GUARANTEED' where id = 1012");
        }
    }
}
