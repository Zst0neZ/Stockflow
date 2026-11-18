package com.stockflow.backend.inventory;

import java.util.List;

public record BatchInventoryPreviewResponse(boolean valid, List<InventoryOperationPreview> operations) {}
