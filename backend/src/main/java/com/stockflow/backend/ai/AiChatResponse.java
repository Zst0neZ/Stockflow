package com.stockflow.backend.ai;

import com.stockflow.backend.inventory.SkuInventoryResult;
import com.stockflow.backend.inventory.InventoryDraftService;
import java.util.List;

public record AiChatResponse(String reply, List<SkuInventoryResult> inventoryLookups, String conversationId,
                             InventoryDraftService.Draft inventoryDraft,
                             List<com.stockflow.backend.inventory.InventorySearchResult> inventorySearches) {}
