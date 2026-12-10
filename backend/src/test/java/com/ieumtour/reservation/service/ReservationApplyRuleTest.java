package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.product.entity.AgeType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static com.ieumtour.product.entity.AgeType.ADULT;
import static com.ieumtour.product.entity.AgeType.CHILD;
import static com.ieumtour.product.entity.AgeType.INFANT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReservationApplyRuleTest {

    private static final Set<AgeType> ADULT_AND_CHILD = Set.of(ADULT, CHILD);

    @Test
    @DisplayName("가격표에 있는 연령만 있으면 통과한다")
    void allAgeTypesInPrices() {
        assertThatCode(() -> ReservationApplyRule.checkAgeTypes(List.of(ADULT, CHILD, ADULT), ADULT_AND_CHILD))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("가격표에 없는 연령은 그 여행자의 칸(travelers[1].ageType)으로 알린다")
    void ageTypeNotInPrices() {
        assertInvalidAgeType(
                () -> ReservationApplyRule.checkAgeTypes(List.of(ADULT, INFANT), ADULT_AND_CHILD),
                "travelers[1].ageType");
    }

    @Test
    @DisplayName("연령이 비어 있으면 가격표가 Set.of여도 터지지 않고 그 칸으로 알린다")
    void nullAgeType() {
        assertInvalidAgeType(
                () -> ReservationApplyRule.checkAgeTypes(Arrays.asList(null, ADULT), ADULT_AND_CHILD),
                "travelers[0].ageType");
    }

    @Test
    @DisplayName("틀린 여행자가 여럿이면 처음 틀린 여행자 하나만 알린다")
    void reportsFirstWrongTravelerOnly() {
        assertInvalidAgeType(
                () -> ReservationApplyRule.checkAgeTypes(List.of(ADULT, INFANT, INFANT), ADULT_AND_CHILD),
                "travelers[1].ageType");
    }

    // 400 INVALID_INPUT 이고 칸 이름이 기대와 같은지 본다.
    private void assertInvalidAgeType(ThrowingCallable check, String expectedField) {
        assertThatThrownBy(check).isInstanceOfSatisfying(BusinessException.class, ex -> {
            assertThat(ex.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
            assertThat(ex.getFieldErrors()).hasSize(1);
            assertThat(ex.getFieldErrors().get(0).field()).isEqualTo(expectedField);
        });
    }
}
