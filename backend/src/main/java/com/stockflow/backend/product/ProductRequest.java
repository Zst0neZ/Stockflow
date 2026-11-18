package com.stockflow.backend.product;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record ProductRequest(
        @NotBlank(message = "SKU 不能为空") @Size(max = 64, message = "SKU 不能超过 64 个字符") String sku,
        @NotBlank(message = "商品名称不能为空") @Size(max = 100, message = "商品名称不能超过 100 个字符") String name,
        @NotBlank(message = "计量单位不能为空") @Size(max = 20, message = "计量单位不能超过 20 个字符") String unit,
        @NotNull(message = "安全库存不能为空") @DecimalMin(value = "0", message = "安全库存不能小于 0")
        @Digits(integer = 16, fraction = 3, message = "安全库存最多保留三位小数") BigDecimal safetyStock
) {}
