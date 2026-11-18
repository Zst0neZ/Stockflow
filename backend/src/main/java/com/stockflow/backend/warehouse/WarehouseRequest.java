package com.stockflow.backend.warehouse;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WarehouseRequest(
        @NotBlank(message = "仓库编码不能为空") @Size(max = 64, message = "仓库编码不能超过 64 个字符") String code,
        @NotBlank(message = "仓库名称不能为空") @Size(max = 100, message = "仓库名称不能超过 100 个字符") String name,
        @NotBlank(message = "仓库地址不能为空") @Size(max = 255, message = "仓库地址不能超过 255 个字符") String address
) {}
