package com.stockflow.backend.warehouse;

import com.stockflow.backend.common.PageResponse;
import com.stockflow.backend.inventory.InventoryRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;

@Service
public class WarehouseService {
    private final WarehouseRepository warehouses;
    private final InventoryRepository inventory;

    public WarehouseService(WarehouseRepository warehouses, InventoryRepository inventory) {
        this.warehouses = warehouses;
        this.inventory = inventory;
    }

    @Transactional(readOnly = true)
    public PageResponse<WarehouseResponse> list(String keyword, Boolean enabled, int page, int size) {
        if (page < 0) throw badRequest("页码不能小于 0");
        if (size < 1 || size > 100) throw badRequest("每页数量必须在 1 到 100 之间");
        // 空字符串配合 LIKE '%%' 表示不限制关键词，也避免 PostgreSQL 将 null 参数推断为 bytea。
        String normalized = keyword == null || keyword.isBlank() ? "" : keyword.trim();
        return PageResponse.from(warehouses.search(normalized, enabled,
                PageRequest.of(page, size, Sort.by("code").ascending())), WarehouseResponse::from);
    }

    @Transactional
    public WarehouseResponse create(WarehouseRequest request) {
        String code = request.code().trim();
        if (warehouses.existsByCode(code)) throw conflict("仓库编码已存在");
        return WarehouseResponse.from(warehouses.save(
                new Warehouse(code, request.name().trim(), request.address().trim())));
    }

    @Transactional
    public WarehouseResponse update(long id, WarehouseRequest request) {
        Warehouse warehouse = getForUpdate(id);
        String code = request.code().trim();
        if (warehouses.existsByCodeAndIdNot(code, id)) throw conflict("仓库编码已存在");
        warehouse.update(code, request.name().trim(), request.address().trim());
        return WarehouseResponse.from(warehouse);
    }

    @Transactional
    public WarehouseResponse setEnabled(long id, boolean enabled) {
        Warehouse warehouse = getForUpdate(id);
        if (!enabled && inventory.existsByWarehouseIdAndQuantityGreaterThan(id, BigDecimal.ZERO)) {
            throw conflict("仓库仍有库存，不能停用");
        }
        warehouse.setEnabled(enabled);
        return WarehouseResponse.from(warehouse);
    }

    private Warehouse getForUpdate(long id) {
        return warehouses.findByIdForUpdate(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "仓库不存在"));
    }
    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
