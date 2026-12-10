package com.stockflow.backend.inventory;

import java.math.BigDecimal;
import java.util.UUID;

public record InventoryOperationPreview(UUID requestId, TransactionType type, Long productId, String sku,
        String productName, String unit, Long warehouseId, String warehouseCode, String warehouseName,
        BigDecimal quantity, BigDecimal beforeQuantity, BigDecimal projectedAfterQuantity, Long inventoryVersion,
        String reason, String note, boolean valid, String error) {}
