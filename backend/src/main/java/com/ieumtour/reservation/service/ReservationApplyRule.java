package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.entity.AgeType;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;

/** 예약 신청(C-10) 단계에서 보는 입력 규칙. 근거: docs/api/reservation.md C-10 「서버가 검사하는 것」 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ReservationApplyRule {


    // 여행자 연령이 출발건 가격표에 있는지 여행자 순서대로 확인
    static void checkAgeTypes(List<AgeType> travelerAgeTypes, Set<AgeType> priceAgeTypes) {
        for (int i = 0; i < travelerAgeTypes.size(); i++) {
            AgeType ageType = travelerAgeTypes.get(i);
            if(ageType == null || !priceAgeTypes.contains(ageType)) throw BusinessException.invalidField("travelers[" + i + "].ageType", "이 출발일에는 신청할 수 없는 연령입니다.");
        }

    }
}
