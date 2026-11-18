package com.stockflow.backend.warehouse;

import org.springframework.web.bind.annotation.*;
import java.util.Comparator;
import java.util.List;
import com.stockflow.backend.common.PageResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/warehouses")
public class WarehouseController {
    private final WarehouseService service;
    public WarehouseController(WarehouseService service) { this.service = service; }

    @GetMapping
    public PageResponse<WarehouseResponse> list(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(keyword, enabled, page, size);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public WarehouseResponse create(@Valid @RequestBody WarehouseRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public WarehouseResponse update(@PathVariable long id, @Valid @RequestBody WarehouseRequest request) {
        return service.update(id, request);
    }

    @PatchMapping("/{id}/status")
    public WarehouseResponse setStatus(@PathVariable long id,
            @Valid @RequestBody WarehouseStatusRequest request) {
        return service.setEnabled(id, request.enabled());
    }
}
