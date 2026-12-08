package com.ieumtour.reservation.dto;


import com.ieumtour.product.entity.AgeType;

import java.util.Map;

public record ReservationPriceResult(long totalAmount, long depositAmount, Map<AgeType, Long> unitPrices) {
    public ReservationPriceResult { unitPrices = Map.copyOf(unitPrices);}
}
