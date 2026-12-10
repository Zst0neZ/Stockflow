package com.stockflow.backend.inventory;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class InventoryPreviewStaleException extends ResponseStatusException {
    static final String CODE = "INVENTORY_PREVIEW_STALE";

    InventoryPreviewStaleException() {
        super(HttpStatus.CONFLICT, "库存预览已失效，请重新预览并确认盘点");
    }
}
