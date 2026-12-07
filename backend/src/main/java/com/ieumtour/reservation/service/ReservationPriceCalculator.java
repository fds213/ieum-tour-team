package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.DeparturePrice;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.Product;
import com.ieumtour.reservation.dto.ReservationPriceResult;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class ReservationPriceCalculator {
    // 정가·할인가 중 청구 가격 미확정. 현재는 DeparturePrice.price를 청구 가격으로 사용한다.

    // 화면의 총액과 서버의 계산 총액이 같은지 확인
    public void verifyExpectedTotal(long calculatedTotalAmount, long expectedTotalAmount) {
        if(calculatedTotalAmount != expectedTotalAmount) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_PRICE_CHANGED);
        }
    }

    public ReservationPriceResult calculate(
            Map<AgeType, Long> unitPrices,      // 연령별 가격표(성인 2만, 유아 1만)
            Map<AgeType, Integer> paxCounts,    // 연령별 인원수
            DepositType depositType,            // FIXED or RATE
            Long depositAmount,                 // FIXED일때 1인 예약금
            Integer depositRate                 // RATE일때 %
    ){
        long totalAmount = 0;
        Map<AgeType, Long> appliedPrices = new EnumMap<>(AgeType.class);

        for(Map.Entry<AgeType, Integer> i : paxCounts.entrySet()) {
            Integer count = i.getValue();
            AgeType ageType = i.getKey();
            Long price = unitPrices.get(ageType);

            if (count == null || count <= 0) {
                continue;
            }

            if(price == null) {
                throw BusinessException.invalidField("travelers", "가격 정보가 없는 연령 구분입니다.");
            } else {
               totalAmount += price * count;
               appliedPrices.put(ageType, price);
            }

        }

        long calculateDeposit = 0;

        if(depositType == DepositType.RATE) {

            int rate = (depositRate != null) ? depositRate : 0;
            calculateDeposit = totalAmount * rate / 100;

        } else if (depositType == DepositType.FIXED){

            long perPerson = (depositAmount != null) ? depositAmount : 0L;

            for(Map.Entry<AgeType, Long> entry : appliedPrices.entrySet()) {
                int count = paxCounts.get(entry.getKey());
                long price = entry.getValue();

                calculateDeposit += Math.min(perPerson, price) * count;
            }
        }
        return new ReservationPriceResult(totalAmount, calculateDeposit, appliedPrices);
    }

    public ReservationPriceResult calculate(
            Product product,
            List<DeparturePrice> departurePrices,
            Map<AgeType, Integer> paxCounts) {

        Map<AgeType, Long> appliedPrices = new EnumMap<>(AgeType.class);

        for (DeparturePrice dp : departurePrices) {
            appliedPrices.put(dp.getAgeType(), dp.getPrice());
        }

        return calculate(appliedPrices, paxCounts, product.getDepositType(), product.getDepositAmount(), product.getDepositRate());
    }


}
