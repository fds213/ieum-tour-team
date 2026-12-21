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
    // 예약 총액 상한(reservation.md 1.5). 화면 estimate.js의 MAX_TOTAL_AMOUNT와 같은 값
    private static final long MAX_TOTAL_AMOUNT = 100_000_000_000L;

    // 청구 금액은 DeparturePrice.price(1인 판매가)로 계산한다(erd.md 3.6). DB list_price(정가)는 청구에 쓰지 않는다.

    // 화면의 총액과 서버의 계산 총액이 같은지 확인
    public void verifyExpectedTotal(long calculatedTotalAmount, long expectedTotalAmount) {
        if(calculatedTotalAmount != expectedTotalAmount) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_PRICE_CHANGED);
        }
    }

    // 예약 금액을 계산하고 long 범위 초과는 여행자 입력 오류로 처리한다.
    public ReservationPriceResult calculate(
            Map<AgeType, Long> unitPrices,
            Map<AgeType, Integer> paxCounts,
            DepositType depositType,
            Long depositAmount,
            Integer depositRate) {
        return calculate(unitPrices, paxCounts, depositType, depositAmount, depositRate, 0);
    }

    // 옵션을 포함한 예약 금액을 계산하고 long 범위 초과는 여행자 입력 오류로 처리한다.
    public ReservationPriceResult calculate(
            Map<AgeType, Long> unitPrices,
            Map<AgeType, Integer> paxCounts,
            DepositType depositType,
            Long depositAmount,
            Integer depositRate,
            long optionAmount) {
        try {
            return calculateExact(unitPrices, paxCounts, depositType, depositAmount, depositRate, optionAmount);
        } catch (ArithmeticException e) {
            throw BusinessException.invalidField("travelers", "예약 금액이 계산 가능한 범위를 넘었습니다.");
        }
    }

    // 연령별 총액과 상품의 예약금 규칙을 원 단위 정수로 계산한다.
    private ReservationPriceResult calculateExact(
            Map<AgeType, Long> unitPrices,      // 연령별 가격표(성인 2만, 유아 1만)
            Map<AgeType, Integer> paxCounts,    // 연령별 인원수
            DepositType depositType,            // FIXED or RATE
            Long depositAmount,                 // FIXED일때 1인 예약금
            Integer depositRate,                // RATE일때 %
            long optionAmount
    ) {
        long totalAmount = 0;
        Map<AgeType, Long> appliedPrices = new EnumMap<>(AgeType.class);

        for(Map.Entry<AgeType, Integer> i : paxCounts.entrySet()) {
            Integer count = i.getValue();
            AgeType ageType = i.getKey();
            Long price = unitPrices.get(ageType);

            if (count == null || count <= 0) {
                continue;
            }

            if (price == null) {
                throw BusinessException.invalidField("travelers", "가격 정보가 없는 연령 구분입니다.");
            }

            long amount = Math.multiplyExact(price, count);
            totalAmount = Math.addExact(totalAmount, amount);
            appliedPrices.put(ageType, price);
        }

        totalAmount = Math.addExact(totalAmount, optionAmount);
        if (totalAmount > MAX_TOTAL_AMOUNT) {
            throw BusinessException.invalidField("travelers", "예약 총액은 1,000억 원을 넘을 수 없습니다. 인원을 줄여 주세요.");
        }

        long calculateDeposit = 0;

        if(depositType == DepositType.RATE) {

            int rate = (depositRate != null) ? depositRate : 0;
            // 총액을 100원 단위와 나머지로 나눠 중간 곱셈 범위 초과를 피한다.
            long hundredsDeposit = Math.multiplyExact(totalAmount / 100, rate);
            long remainderDeposit = (totalAmount % 100) * rate / 100;
            calculateDeposit = Math.addExact(hundredsDeposit, remainderDeposit);

        } else if (depositType == DepositType.FIXED){

            long perPerson = (depositAmount != null) ? depositAmount : 0L;

            for(Map.Entry<AgeType, Long> entry : appliedPrices.entrySet()) {
                int count = paxCounts.get(entry.getKey());
                long price = entry.getValue();

                long amount = Math.multiplyExact(Math.min(perPerson, price), count);
                calculateDeposit = Math.addExact(calculateDeposit, amount);
            }
        }
        return new ReservationPriceResult(totalAmount, calculateDeposit, appliedPrices);
    }

    // 상품과 출발건 가격을 계산 메서드에 넘긴다.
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
