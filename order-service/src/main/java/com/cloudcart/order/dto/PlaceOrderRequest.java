package com.cloudcart.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record PlaceOrderRequest(
        @NotEmpty @Size(max = 50) @Valid List<Item> items,
        @Size(max = 300) String shippingAddress) {

    public record Item(@NotNull Long productId, @Min(1) @Max(100) int quantity) {
    }
}
