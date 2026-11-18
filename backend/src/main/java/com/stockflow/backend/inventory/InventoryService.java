package com.stockflow.backend.inventory;

import com.stockflow.backend.product.Product;
import com.stockflow.backend.product.ProductRepository;
import com.stockflow.backend.user.User;
import com.stockflow.backend.user.UserRepository;
import com.stockflow.backend.warehouse.Warehouse;
import com.stockflow.backend.warehouse.WarehouseRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.stockflow.backend.common.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.time.Instant;

@Service
public class InventoryService {
    private final InventoryRepository inventory;
    private final InventoryTransactionRepository transactions;
    private final ProductRepository products;
    private final WarehouseRepository warehouses;
    private final UserRepository users;

    public InventoryService(InventoryRepository inventory, InventoryTransactionRepository transactions,
            ProductRepository products, WarehouseRepository warehouses, UserRepository users) {
        this.inventory=inventory; this.transactions=transactions; this.products=products;
        this.warehouses=warehouses; this.users=users;
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryResponse> list(String keyword, Long warehouseId, Boolean lowStock,
                                                 int page, int size) {
        PageRequest pageable = pageRequest(page, size, Sort.unsorted());
        String normalized = keyword == null || keyword.isBlank() ? null : keyword.trim();
        return PageResponse.from(inventory.search(normalized, warehouseId, lowStock, pageable), InventoryResponse::from);
    }

    @Transactional
    public InventoryTransactionResponse operate(InventoryOperationRequest request, long operatorId) {
        transactions.lockRequestId(request.requestId());
        Optional<InventoryTransaction> duplicate = transactions.findByRequestId(request.requestId());
        if (duplicate.isPresent()) return duplicateResponse(duplicate.get(), request);
        Product product = products.findByIdForUpdate(request.productId()).orElseThrow(() -> notFound("商品不存在"));
        Warehouse warehouse = warehouses.findById(request.warehouseId()).orElseThrow(() -> notFound("仓库不存在"));
        User operator = users.findById(operatorId).orElseThrow(() -> notFound("操作用户不存在"));
        Inventory current = inventory.findForUpdate(product.getId(), warehouse.getId())
                .orElseGet(() -> inventory.saveAndFlush(new Inventory(product, warehouse)));
        return InventoryTransactionResponse.from(execute(request, product, warehouse, operator, current));
    }

    @Transactional(readOnly = true)
    public BatchInventoryPreviewResponse preview(BatchInventoryOperationRequest batch) {
        rejectDuplicateRequestIds(batch.operations());
        Map<String, BigDecimal> projected = new HashMap<>();
        List<InventoryOperationPreview> result = new ArrayList<>();
        for (InventoryOperationRequest request : batch.operations()) {
            Product product = products.findById(request.productId()).orElse(null);
            Warehouse warehouse = warehouses.findById(request.warehouseId()).orElse(null);
            String error = validateReferencesAndQuantity(request, product, warehouse);
            BigDecimal before = null;
            BigDecimal after = null;
            if (error == null) {
                String stockKey = key(product.getId(), warehouse.getId());
                before = projected.computeIfAbsent(stockKey, ignored -> inventory
                        .findByProductIdAndWarehouseId(product.getId(), warehouse.getId())
                        .map(Inventory::getQuantity).orElse(BigDecimal.ZERO));
                after = calculateAfter(request, before);
                if (after.signum() < 0) error = "库存不足，当前预计库存为 " + before.stripTrailingZeros().toPlainString();
                else if (after.compareTo(before) == 0) error = "库存数量没有变化";
                else projected.put(stockKey, after);
            }
            result.add(new InventoryOperationPreview(request.requestId(), request.type(), request.productId(),
                    product == null ? null : product.getSku(), product == null ? null : product.getName(),
                    product == null ? null : product.getUnit(), request.warehouseId(),
                    warehouse == null ? null : warehouse.getCode(), warehouse == null ? null : warehouse.getName(),
                    request.quantity(), before, after, request.reason().trim(), cleanNote(request.note()),
                    error == null, error));
        }
        return new BatchInventoryPreviewResponse(result.stream().allMatch(InventoryOperationPreview::valid), result);
    }

    @Transactional
    public BatchInventoryOperationResponse operateBatch(BatchInventoryOperationRequest batch, long operatorId) {
        rejectDuplicateRequestIds(batch.operations());
        batch.operations().stream().map(InventoryOperationRequest::requestId).sorted()
                .forEach(transactions::lockRequestId);
        List<InventoryTransaction> existing = batch.operations().stream()
                .map(request -> transactions.findByRequestId(request.requestId()).orElse(null))
                .filter(Objects::nonNull).toList();
        if (!existing.isEmpty()) {
            if (existing.size() != batch.operations().size()) {
                throw conflict("批量请求同时包含已执行和未执行的操作，请保持原批次内容后重试");
            }
            List<InventoryTransactionResponse> responses = new ArrayList<>();
            for (InventoryOperationRequest request : batch.operations()) {
                responses.add(duplicateResponse(transactions.findByRequestId(request.requestId()).orElseThrow(), request));
            }
            return new BatchInventoryOperationResponse("COMPLETED", responses);
        }

        User operator = users.findById(operatorId).orElseThrow(() -> notFound("操作用户不存在"));
        if (!operator.isEnabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号已停用");
        Map<Long, Product> productMap = new HashMap<>();
        batch.operations().stream().map(InventoryOperationRequest::productId).distinct().sorted().forEach(id ->
                productMap.put(id, products.findByIdForUpdate(id).orElseThrow(() -> notFound("商品不存在: " + id))));
        Map<Long, Warehouse> warehouseMap = batch.operations().stream().map(InventoryOperationRequest::warehouseId)
                .distinct().collect(Collectors.toMap(Function.identity(), id -> warehouses.findById(id)
                        .orElseThrow(() -> notFound("仓库不存在: " + id))));

        Map<String, Inventory> stockMap = new HashMap<>();
        batch.operations().stream().sorted(Comparator.comparing(InventoryOperationRequest::productId)
                .thenComparing(InventoryOperationRequest::warehouseId)).forEach(request -> {
            String stockKey = key(request.productId(), request.warehouseId());
            stockMap.computeIfAbsent(stockKey, ignored -> inventory
                    .findForUpdate(request.productId(), request.warehouseId())
                    .orElseGet(() -> inventory.saveAndFlush(new Inventory(
                            productMap.get(request.productId()), warehouseMap.get(request.warehouseId())))));
        });

        List<InventoryTransactionResponse> responses = new ArrayList<>();
        for (InventoryOperationRequest request : batch.operations()) {
            Product product = productMap.get(request.productId());
            Warehouse warehouse = warehouseMap.get(request.warehouseId());
            responses.add(InventoryTransactionResponse.from(execute(request, product, warehouse, operator,
                    stockMap.get(key(product.getId(), warehouse.getId())))));
        }
        return new BatchInventoryOperationResponse("COMPLETED", responses);
    }

    private InventoryTransaction execute(InventoryOperationRequest request, Product product, Warehouse warehouse,
                                         User operator, Inventory current) {
        if (!product.isEnabled()) throw conflict("商品已停用，不能执行库存操作");
        if (!warehouse.isEnabled()) throw conflict("仓库已停用，不能执行库存操作");
        if (!operator.isEnabled()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号已停用");
        if (request.type() != TransactionType.ADJUSTMENT && request.quantity().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "入库或出库数量必须大于 0");
        }
        BigDecimal before = current.getQuantity();
        BigDecimal after = calculateAfter(request, before);
        if (after.signum() < 0) throw conflict("库存不足，当前库存为 " + before.stripTrailingZeros().toPlainString());
        BigDecimal change = after.subtract(before);
        if (change.signum() == 0) throw conflict("库存数量没有变化，无需生成流水");
        current.changeQuantity(after);
        return transactions.save(new InventoryTransaction(request.requestId(), product, warehouse,
                request.type(), change, before, after, request.reason().trim(), cleanNote(request.note()), operator));
    }

    @Transactional(readOnly = true)
    public PageResponse<InventoryTransactionResponse> listTransactions(TransactionType type, Long productId,
            Long warehouseId, Long operatorId, Instant from, Instant to, int page, int size) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "开始时间必须早于结束时间");
        }
        PageRequest pageable = pageRequest(page, size, Sort.by("createdAt").descending());
        Instant effectiveFrom = from == null ? Instant.EPOCH : from;
        Instant effectiveTo = to == null ? Instant.parse("9999-12-31T23:59:59Z") : to;
        return PageResponse.from(transactions.search(type, productId, warehouseId, operatorId,
                        effectiveFrom, effectiveTo, pageable),
                InventoryTransactionResponse::from);
    }

    private static String key(Long productId, Long warehouseId) { return productId + ":" + warehouseId; }
    private static String cleanNote(String note) { return note == null || note.isBlank() ? null : note.trim(); }
    private static BigDecimal calculateAfter(InventoryOperationRequest request, BigDecimal before) {
        return switch (request.type()) {
            case STOCK_IN -> before.add(request.quantity());
            case STOCK_OUT -> before.subtract(request.quantity());
            case ADJUSTMENT -> request.quantity();
        };
    }
    private static String validateReferencesAndQuantity(InventoryOperationRequest request, Product product,
                                                        Warehouse warehouse) {
        if (product == null) return "商品不存在";
        if (warehouse == null) return "仓库不存在";
        if (!product.isEnabled()) return "商品已停用";
        if (!warehouse.isEnabled()) return "仓库已停用";
        if (request.type() != TransactionType.ADJUSTMENT && request.quantity().signum() <= 0) {
            return "入库或出库数量必须大于 0";
        }
        return null;
    }
    private static void rejectDuplicateRequestIds(List<InventoryOperationRequest> operations) {
        Set<UUID> ids = new HashSet<>();
        if (operations.stream().anyMatch(operation -> !ids.add(operation.requestId()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "同一批次不能包含重复的请求编号");
        }
    }
    private static InventoryTransactionResponse duplicateResponse(InventoryTransaction previous,
                                                                  InventoryOperationRequest request) {
        BigDecimal previousInput = previous.getType() == TransactionType.ADJUSTMENT
                ? previous.getAfterQuantity() : previous.getChangeQuantity().abs();
        if (previous.getType() != request.type()
                || !previous.getProduct().getId().equals(request.productId())
                || !previous.getWarehouse().getId().equals(request.warehouseId())
                || previousInput.compareTo(request.quantity()) != 0
                || !previous.getReason().equals(request.reason().trim())
                || !Objects.equals(previous.getNote(), cleanNote(request.note()))) {
            throw conflict("同一请求编号不能用于不同的库存操作");
        }
        return InventoryTransactionResponse.from(previous);
    }
    private static PageRequest pageRequest(int page, int size, Sort sort) {
        if (page < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码不能小于 0");
        if (size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "每页数量必须在 1 到 100 之间");
        }
        return PageRequest.of(page, size, sort);
    }
    private static ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND, message); }
    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
}
