package com.stockflow.backend.inventory;

import java.math.BigDecimal;
import java.time.Instant;

public record InventoryResponse(Long productId, String sku, String productName, String unit,
        Long warehouseId, String warehouseCode, String warehouseName, BigDecimal quantity,
        BigDecimal safetyStock, boolean lowStock, Instant updatedAt) {
    public static InventoryResponse from(InventoryView view) {
        return new InventoryResponse(view.getProductId(), view.getSku(), view.getProductName(), view.getUnit(),
                view.getWarehouseId(), view.getWarehouseCode(), view.getWarehouseName(), view.getQuantity(),
                view.getSafetyStock(), Boolean.TRUE.equals(view.getLowStock()), view.getUpdatedAt());
    }
}
