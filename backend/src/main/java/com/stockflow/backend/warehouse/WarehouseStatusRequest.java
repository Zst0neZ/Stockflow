package com.stockflow.backend.warehouse;

import jakarta.validation.constraints.NotNull;

public record WarehouseStatusRequest(@NotNull(message = "启用状态不能为空") Boolean enabled) {}
