package com.cloudcart.order.dto;

import com.cloudcart.order.domain.Order;
import com.cloudcart.order.domain.OrderItem;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponse(Long id, Long userId, String status, BigDecimal total, String shippingAddress,
                            List<Line> items, Instant createdAt, Instant cancelledAt) {

    public record Line(Long productId, String productName, BigDecimal unitPrice, int quantity, BigDecimal lineTotal) {

        static Line from(OrderItem i) {
            return new Line(i.getProductId(), i.getProductName(), i.getUnitPrice(), i.getQuantity(), i.lineTotal());
        }
    }

    public static OrderResponse from(Order o) {
        return new OrderResponse(o.getId(), o.getUserId(), o.getStatus().name(), o.getTotal(), o.getShippingAddress(),
                o.getItems().stream().map(Line::from).toList(), o.getCreatedAt(), o.getCancelledAt());
    }
}
