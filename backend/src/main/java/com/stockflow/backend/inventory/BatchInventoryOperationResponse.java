package com.stockflow.backend.inventory;

import java.util.List;

public record BatchInventoryOperationResponse(String status, List<InventoryTransactionResponse> transactions) {}
