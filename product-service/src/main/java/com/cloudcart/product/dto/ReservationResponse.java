package com.cloudcart.product.dto;

import java.math.BigDecimal;
import java.util.List;

public record ReservationResponse(List<ReservedItem> items) {

    public record ReservedItem(Long productId, String name, BigDecimal unitPrice, int quantity) {
    }
}
