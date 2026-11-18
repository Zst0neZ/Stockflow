package com.stockflow.backend.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InventoryTransactionResponse(Long id, UUID requestId, TransactionType type,
        Long productId, String sku, String productName, String unit,
        Long warehouseId, String warehouseCode, String warehouseName,
        BigDecimal changeQuantity, BigDecimal beforeQuantity, BigDecimal afterQuantity,
        String reason, String note, String operatorId, String operatorDisplayName, Instant createdAt) {
    public static InventoryTransactionResponse from(InventoryTransaction value) {
        return new InventoryTransactionResponse(value.getId(), value.getRequestId(), value.getType(),
                value.getProduct().getId(), value.getProduct().getSku(), value.getProduct().getName(), value.getProduct().getUnit(),
                value.getWarehouse().getId(), value.getWarehouse().getCode(), value.getWarehouse().getName(),
                value.getChangeQuantity(), value.getBeforeQuantity(), value.getAfterQuantity(), value.getReason(),
                value.getNote(), value.getOperator().getId().toString(), value.getOperator().getDisplayName(), value.getCreatedAt());
    }
}
