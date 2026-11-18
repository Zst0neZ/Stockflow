package com.stockflow.backend.inventory;

import java.math.BigDecimal;
import java.time.Instant;

public interface InventoryView {
    Long getProductId();
    String getSku();
    String getProductName();
    String getUnit();
    Long getWarehouseId();
    String getWarehouseCode();
    String getWarehouseName();
    BigDecimal getQuantity();
    BigDecimal getSafetyStock();
    Boolean getLowStock();
    Instant getUpdatedAt();
}
