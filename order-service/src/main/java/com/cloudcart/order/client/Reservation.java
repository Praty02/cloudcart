package com.cloudcart.order.client;

import java.math.BigDecimal;
import java.util.List;

/** Response of product-service's reserve endpoint. */
public record Reservation(List<ReservedItem> items) {

    public record ReservedItem(Long productId, String name, BigDecimal unitPrice, int quantity) {
    }
}
