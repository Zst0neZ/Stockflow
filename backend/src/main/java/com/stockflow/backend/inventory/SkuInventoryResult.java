package com.stockflow.backend.inventory;

import com.stockflow.backend.common.PageResponse;
import java.time.Instant;

public record SkuInventoryResult(String sku, String status, String message,
        PageResponse<InventoryResponse> inventory, Instant queriedAt) {}
