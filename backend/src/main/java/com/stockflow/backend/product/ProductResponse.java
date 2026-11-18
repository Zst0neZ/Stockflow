package com.stockflow.backend.product;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(Long id, String sku, String name, String unit, BigDecimal safetyStock,
                              boolean enabled, Instant createdAt, Instant updatedAt) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(product.getId(), product.getSku(), product.getName(), product.getUnit(),
                product.getSafetyStock(), product.isEnabled(), product.getCreatedAt(), product.getUpdatedAt());
    }
}
