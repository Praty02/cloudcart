package com.cloudcart.product.dto;

import com.cloudcart.product.domain.Product;
import java.math.BigDecimal;

public record ProductResponse(Long id, String name, String description, String category,
                              BigDecimal price, int stock, boolean inStock, String imageUrl) {

    public static ProductResponse from(Product p) {
        return new ProductResponse(p.getId(), p.getName(), p.getDescription(), p.getCategory(),
                p.getPrice(), p.getStock(), p.getStock() > 0, p.getImageUrl());
    }
}
