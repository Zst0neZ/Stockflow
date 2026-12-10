package com.stockflow.backend.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BatchInventoryOperationRequest(
        @NotEmpty(message = "库存操作列表不能为空")
        @Size(max = 100, message = "一次最多提交 100 条库存操作")
        List<@NotNull(message = "库存操作不能为空") @Valid InventoryOperationRequest> operations
) {}
