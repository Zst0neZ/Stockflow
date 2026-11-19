package com.stockflow.backend.ai;

import com.stockflow.backend.inventory.InventoryDraftService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import java.util.List;

public class InventoryDraftTools {
    private final InventoryDraftService service;
    private InventoryDraftService.Draft draft;

    public InventoryDraftTools(InventoryDraftService service) {
        this.service = service;
    }

    @Tool(description = "生成待人工确认的库存草稿，不执行。根据自然语言和对话上下文理解入库、出库、盘点，最多20条。商品和仓库可用名称或编码，不要求固定格式；后端查询真实记录，有多项匹配时返回候选供选择。")
    public InventoryDraftService.Draft proposeInventoryOperations(
            @ToolParam(description = "sku填写商品SKU或名称，warehouseCode填写仓库编码或名称，均可来自上下文，不要凭空编造编码。拆分紧贴SKU的数量，例如DEMO-KEYBOARD20个解析sku=DEMO-KEYBOARD、quantity=20。type为STOCK_IN入库、STOCK_OUT出库、ADJUSTMENT盘点，盘点quantity为最终库存；reason未提供时填AI辅助库存操作，note可为空。")
            List<InventoryDraftService.Candidate> operations) {
        // Only one batch per turn prevents repeated model tool calls from duplicating drafts.
        if (draft == null) draft = service.resolve(operations);
        return draft;
    }

    public InventoryDraftService.Draft draft() { return draft; }
}
