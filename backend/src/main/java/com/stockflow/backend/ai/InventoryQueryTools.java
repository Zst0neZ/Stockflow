package com.stockflow.backend.ai;

import com.stockflow.backend.inventory.InventoryService;
import com.stockflow.backend.inventory.SkuInventoryResult;
import com.stockflow.backend.inventory.InventorySearchResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import java.util.ArrayList;
import java.util.List;

// 每次聊天请求创建一个实例，查询记录不会跨用户共享。
public class InventoryQueryTools {
    private final InventoryService service;
    private final List<String> userMessages;
    private final List<SkuInventoryResult> results = new ArrayList<>();
    private final List<InventorySearchResult> searches = new ArrayList<>();

    public InventoryQueryTools(InventoryService service, String userMessage) {
        this(service, List.of(userMessage));
    }

    public InventoryQueryTools(InventoryService service, List<String> userMessages) {
        this.service = service;
        this.userMessages = List.copyOf(userMessages);
    }

    @Tool(description = "按用户提供的完整 SKU 精确查询真实库存，区分大小写。每页最多20个启用仓库。不得猜测SKU；未找到不代表库存为0。只读查询。")
    public SkuInventoryResult queryInventoryBySku(
            @ToolParam(description = "用户明确提供的完整商品SKU，不是商品名称") String sku,
            @ToolParam(description = "页码，从0开始。首次查询用0") int page) {
        if (sku == null || sku.isBlank() || sku.trim().length() > 64 || userMessages.stream().noneMatch(text -> text.contains(sku.trim()))) {
            var invalid = new SkuInventoryResult(sku, "INVALID_SKU", "请用户提供完整SKU；当前保留的用户消息中没有该编码，不允许猜测",
                    new com.stockflow.backend.common.PageResponse<>(List.of(), 0, 20, 0, 0), java.time.Instant.now());
            results.add(invalid);
            return invalid;
        }
        SkuInventoryResult result = service.lookupSku(sku, page);
        results.add(result);
        return result;
    }

    public List<SkuInventoryResult> results() {
        return List.copyOf(results);
    }

    @Tool(description = "按商品名称、SKU片段或关键词查询真实库存，支持仓库名称或编码、低库存筛选和分页。用户问有哪些商品、27寸显示器、键盘等时优先使用，不要求完整SKU。只读。")
    public InventorySearchResult searchInventory(
            @ToolParam(description = "商品关键词，可为空表示所有商品；最多3个空格分隔词，全部匹配，例如27寸 显示器。27寸与27英寸及常见空格等价；不要传整句问话") String keyword,
            @ToolParam(description = "仓库名称或编码，可为空表示所有启用仓库；可从上下文识别。指定仓库时必须传入，不可忽略筛选") String warehouseReference,
            @ToolParam(description = "只看低库存时为true，否则false") boolean lowStock,
            @ToolParam(description = "页码从0开始，首次用0，每页最多20条") int page) {
        var result = service.searchInventory(keyword, warehouseReference, lowStock, page);
        searches.add(result);
        return result;
    }

    public List<InventorySearchResult> searches() { return List.copyOf(searches); }
}
