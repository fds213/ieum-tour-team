package com.ieumtour.common;

import com.ieumtour.product.entity.Departure;

// CI에서 좌석 규칙의 실패 메시지를 확인하기 위한 예시다. 실행하는 곳은 없다.
final class SeatRuleExample {
    // 상품 서비스 밖에서 두 메서드를 직접 부르면 각각 어느 줄인지 알려 줘야 한다.
    static void changeSeats(Departure departure) {
        departure.occupy(1);
        departure.release(1);
    }
}
