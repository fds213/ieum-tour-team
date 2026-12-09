package com.ieumtour.product.service;

import com.ieumtour.product.entity.Departure;
import java.util.function.IntConsumer;

// 같은 패키지의 다른 클래스에서 메서드 참조를 써도 CI가 실패하는지 확인하는 예시다.
final class SeatReferenceExample {
    // 같은 패키지에서 직접 부르는 경우도 함께 확인한다.
    static void changeSeats(Departure departure) {
        departure.occupy(1);
        departure.release(1);
    }

    // 좌석 잡기 메서드를 참조한다.
    static IntConsumer occupy(Departure departure) {
        return departure::occupy;
    }

    // 좌석 풀기 메서드를 참조한다.
    static IntConsumer release(Departure departure) {
        return departure::release;
    }
}
