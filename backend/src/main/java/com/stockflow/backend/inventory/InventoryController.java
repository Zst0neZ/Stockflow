package com.stockflow.backend.inventory;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import com.stockflow.backend.common.PageResponse;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {
    private final InventoryService service;
    public InventoryController(InventoryService service) { this.service = service; }

    @ExceptionHandler(InventoryPreviewStaleException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> previewStale(InventoryPreviewStaleException exception) {
        return Map.of("message", exception.getReason(), "code", InventoryPreviewStaleException.CODE);
    }

    @GetMapping
    public PageResponse<InventoryResponse> list(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Boolean lowStock,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(keyword, warehouseId, lowStock, page, size);
    }

    @PostMapping("/transactions") @ResponseStatus(HttpStatus.CREATED)
    public InventoryTransactionResponse operate(@Valid @RequestBody InventoryOperationRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return service.operate(request, Long.parseLong(jwt.getSubject()));
    }

    @PostMapping("/operations/preview")
    public BatchInventoryPreviewResponse preview(@Valid @RequestBody BatchInventoryOperationRequest request) {
        return service.preview(request);
    }

    @PostMapping("/operations/batch") @ResponseStatus(HttpStatus.CREATED)
    public BatchInventoryOperationResponse operateBatch(@Valid @RequestBody BatchInventoryOperationRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return service.operateBatch(request, Long.parseLong(jwt.getSubject()));
    }

    @GetMapping("/transactions")
    public PageResponse<InventoryTransactionResponse> transactions(@RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.listTransactions(type, productId, warehouseId, operatorId, from, to, page, size);
    }
}
