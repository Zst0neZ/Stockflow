package com.stockflow.backend.product;

import jakarta.validation.constraints.NotNull;

public record ProductStatusRequest(@NotNull(message = "启用状态不能为空") Boolean enabled) {}
