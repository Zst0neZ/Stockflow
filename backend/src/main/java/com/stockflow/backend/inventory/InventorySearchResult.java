package com.stockflow.backend.inventory;

import com.stockflow.backend.common.PageResponse;
import java.time.Instant;
import java.util.List;

public record InventorySearchResult(String keyword, String warehouseReference, String status, String message,
                                    PageResponse<InventoryResponse> inventory,
                                    List<WarehouseChoice> warehouseCandidates, Instant queriedAt) {
    public record WarehouseChoice(String code, String name, boolean enabled) {}
}
