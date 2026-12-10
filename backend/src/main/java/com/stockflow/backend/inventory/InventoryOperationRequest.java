package com.stockflow.backend.inventory;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record InventoryOperationRequest(
        @NotNull(message = "请求编号不能为空") UUID requestId,
        @NotNull(message = "操作类型不能为空") TransactionType type,
        @NotNull(message = "商品不能为空") @Positive(message = "商品 ID 不正确") Long productId,
        @NotNull(message = "仓库不能为空") @Positive(message = "仓库 ID 不正确") Long warehouseId,
        @NotNull(message = "数量不能为空") @DecimalMin(value = "0", message = "数量不能小于 0")
        @Digits(integer = 16, fraction = 3, message = "数量最多保留三位小数") BigDecimal quantity,
        @NotBlank(message = "操作原因不能为空") @Size(max = 200, message = "操作原因不能超过 200 个字符") String reason,
        @Size(max = 500, message = "备注不能超过 500 个字符") String note,
        @Min(value = -1, message = "预览库存版本不正确") Long expectedInventoryVersion
) {}
