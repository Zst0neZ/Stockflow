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
import com.stockflow.backend.common.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.time.Instant;

@Service
public class InventoryService {
    private static final long NO_INVENTORY_VERSION = -1;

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
    public InventorySearchResult searchInventory(String keyword, String warehouseReference, boolean lowStock, int page) {
        PageRequest pageable = pageRequest(page, 20, Sort.unsorted());
        String query = keyword == null ? "" : keyword.trim();
        String reference = warehouseReference == null ? "" : warehouseReference.trim();
        var empty = new PageResponse<InventoryResponse>(List.of(), page, 20, 0, 0);
        if (query.length() > 100 || reference.length() > 100) {
            return new InventorySearchResult(query, reference, "INVALID_QUERY", "关键词和仓库名称最多100个字符", empty, List.of(), Instant.now());
        }
        // Literal terms: do not turn user '%' or '_' into SQL wildcards.
        String normalized = java.text.Normalizer.normalize(query, java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replace("英寸", "寸").trim();
        String[] terms = normalized.isBlank() ? new String[0] : normalized.split("\\s+");
        if (terms.length > 3) {
            return new InventorySearchResult(query, reference, "INVALID_QUERY", "请提取最多3个商品关键词，例如27寸 显示器", empty, List.of(), Instant.now());
        }
        Long warehouseId = null;
        if (!reference.isBlank()) {
            var exact = warehouses.findByCode(reference);
            var matches = exact.isPresent() ? List.of(exact.get())
                    : warehouses.findDraftMatches(reference, PageRequest.of(0, 2));
            var choices = matches.stream().map(w -> new InventorySearchResult.WarehouseChoice(w.getCode(), w.getName(), w.isEnabled())).toList();
            if (matches.isEmpty()) {
                return new InventorySearchResult(query, reference, "WAREHOUSE_NOT_FOUND", "未找到该仓库，请补充名称或编码；未扩大到其他仓库查询", empty, choices, Instant.now());
            }
            if (matches.size() > 1) {
                return new InventorySearchResult(query, reference, "AMBIGUOUS_WAREHOUSE", "匹配到多个仓库，请选择编码；当前最多列出2个候选，可能还有其他匹配", empty, choices, Instant.now());
            }
            if (!matches.getFirst().isEnabled()) {
                return new InventorySearchResult(query, reference, "WAREHOUSE_DISABLED", "该仓库已停用，不在当前库存查询范围内", empty, choices, Instant.now());
            }
            warehouseId = matches.getFirst().getId();
        }
        var result = PageResponse.from(inventory.searchForAi(terms.length > 0 ? terms[0] : "",
                terms.length > 1 ? terms[1] : "", terms.length > 2 ? terms[2] : "", warehouseId, lowStock, pageable), InventoryResponse::from);
        if (result.totalElements() == 0 && !normalized.isBlank()) {
            // Approximation belongs in retrieval, rather than an ever-growing model prompt.
            var fragments = new LinkedHashSet<String>();
            for (String term : terms) {
                int[] letters = term.replaceAll("[^\\p{L}\\p{N}]", "").codePoints().toArray();
                for (int i = 0; i + 1 < letters.length; i++) fragments.add(new String(letters, i, 2));
            }
            if (!fragments.isEmpty()) {
                var nearby = PageResponse.from(inventory.searchNearForAi(String.join("|", fragments), warehouseId, lowStock, pageable), InventoryResponse::from);
                if (nearby.totalElements() > 0) {
                    return new InventorySearchResult(query, reference, "APPROXIMATE_MATCH",
                            nearby.content().isEmpty() ? "近似结果页码超出范围，请查询较小页码" :
                            "未命中全部关键词，以下是按商品名称或SKU相似片段找到的近似结果；已保留仓库和低库存筛选。请核对名称、规格和SKU，不代表完全符合原条件。每页最多20条。",
                            nearby, List.of(), Instant.now());
                }
            }
        }
        String message = result.totalElements() == 0 ? "未找到符合条件的启用商品/仓库组合，不代表库存为0；可换更宽的关键词查询" :
                result.content().isEmpty() ? "页码超出范围，请查询较小页码" :
                "按商品关键词和仓库查询实时库存；无库存记录按0展示。每页最多20条，不推算未取回结果或全仓合计。";
        return new InventorySearchResult(query, reference, result.totalElements() == 0 ? "NO_MATCH" : "FOUND", message, result, List.of(), Instant.now());
    }

    @Transactional(readOnly = true)
    public SkuInventoryResult lookupSku(String sku, int page) {
        if (sku == null || sku.isBlank() || sku.trim().length() > 64) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供不超过 64 个字符的完整 SKU");
        }
        PageRequest pageable = pageRequest(page, 20, Sort.unsorted());
        String exactSku = sku.trim();
        Product product = products.findBySku(exactSku).orElse(null);
        String status = product == null ? "NOT_FOUND" : !product.isEnabled() ? "DISABLED" : "FOUND";
        if (!status.equals("FOUND")) {
            return new SkuInventoryResult(exactSku, status,
                    product == null ? "未找到该 SKU，请检查大小写和完整编码" : "商品已停用，不在当前库存查询范围内",
                    new PageResponse<>(List.of(), page, 20, 0, 0), Instant.now());
        }
        var result = PageResponse.from(inventory.searchByExactSku(exactSku, pageable), InventoryResponse::from);
        String message = result.totalElements() == 0 ? "商品存在，但没有启用仓库" :
                result.content().isEmpty() ? "页码超出范围，请查询较小的页码" :
                "按启用仓库列出实时库存；无库存记录按 0 展示。分页结果不能作为全部仓库合计。";
        return new SkuInventoryResult(exactSku, "FOUND", message, result, Instant.now());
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
        Warehouse warehouse = warehouses.findByIdForUpdate(request.warehouseId()).orElseThrow(() -> notFound("仓库不存在"));
        User operator = users.findById(operatorId).orElseThrow(() -> notFound("操作用户不存在"));
        Inventory current = inventory.findForUpdate(product.getId(), warehouse.getId()).orElse(null);
        requireCurrentPreview(request, current);
        if (current == null) {
            current = inventory.saveAndFlush(new Inventory(product, warehouse));
        }
        return InventoryTransactionResponse.from(execute(request, product, warehouse, operator, current));
    }

    @Transactional(readOnly = true)
    public BatchInventoryPreviewResponse preview(BatchInventoryOperationRequest batch) {
        rejectDuplicateRequestIds(batch.operations());
        Map<StockKey, StockSnapshot> projected = new HashMap<>();
        List<InventoryOperationPreview> result = new ArrayList<>();
        for (InventoryOperationRequest request : batch.operations()) {
            Product product = products.findById(request.productId()).orElse(null);
            Warehouse warehouse = warehouses.findById(request.warehouseId()).orElse(null);
            String error = validateReferencesAndQuantity(request, product, warehouse);
            BigDecimal before = null;
            BigDecimal after = null;
            Long version = null;
            if (error == null) {
                StockKey stockKey = stockKey(request);
                StockSnapshot snapshot = projected.computeIfAbsent(stockKey, ignored -> inventory
                        .findByProductIdAndWarehouseId(product.getId(), warehouse.getId())
                        .map(current -> new StockSnapshot(current.getQuantity(), current.getVersion()))
                        .orElse(new StockSnapshot(BigDecimal.ZERO, NO_INVENTORY_VERSION)));
                before = snapshot.quantity();
                version = snapshot.version();
                after = calculateAfter(request, before);
                if (after.signum() < 0) error = "库存不足，当前预计库存为 " + before.stripTrailingZeros().toPlainString();
                else if (after.compareTo(before) == 0) error = "库存数量没有变化";
                else projected.put(stockKey, new StockSnapshot(after, version));
            }
            result.add(new InventoryOperationPreview(request.requestId(), request.type(), request.productId(),
                    product == null ? null : product.getSku(), product == null ? null : product.getName(),
                    product == null ? null : product.getUnit(), request.warehouseId(),
                    warehouse == null ? null : warehouse.getCode(), warehouse == null ? null : warehouse.getName(),
                    request.quantity(), before, after, version, request.reason().trim(), cleanNote(request.note()),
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
        Map<Long, Warehouse> warehouseMap = new HashMap<>();
        batch.operations().stream().map(InventoryOperationRequest::warehouseId).distinct().sorted().forEach(id ->
                warehouseMap.put(id, warehouses.findByIdForUpdate(id).orElseThrow(() -> notFound("仓库不存在: " + id))));

        Map<StockKey, Inventory> stockMap = new HashMap<>();
        batch.operations().stream().map(InventoryService::stockKey).distinct()
                .sorted(Comparator.comparingLong(StockKey::productId).thenComparingLong(StockKey::warehouseId))
                .forEach(key -> stockMap.put(key, inventory.findForUpdate(key.productId(), key.warehouseId()).orElse(null)));

        // Compare every adjustment against the locked initial state, including pairs with no inventory row yet.
        for (InventoryOperationRequest request : batch.operations()) {
            requireCurrentPreview(request, stockMap.get(stockKey(request)));
        }

        List<InventoryTransactionResponse> responses = new ArrayList<>();
        for (InventoryOperationRequest request : batch.operations()) {
            Product product = productMap.get(request.productId());
            Warehouse warehouse = warehouseMap.get(request.warehouseId());
            Inventory current = stockMap.computeIfAbsent(stockKey(request),
                    ignored -> inventory.saveAndFlush(new Inventory(product, warehouse)));
            responses.add(InventoryTransactionResponse.from(execute(request, product, warehouse, operator, current)));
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

    private record StockKey(long productId, long warehouseId) {}
    private record StockSnapshot(BigDecimal quantity, long version) {}

    private static StockKey stockKey(InventoryOperationRequest request) {
        return new StockKey(request.productId(), request.warehouseId());
    }

    private static void requireCurrentPreview(InventoryOperationRequest request, Inventory current) {
        if (request.type() != TransactionType.ADJUSTMENT) return;
        long currentVersion = current == null ? NO_INVENTORY_VERSION : current.getVersion();
        if (!Objects.equals(request.expectedInventoryVersion(), currentVersion)) {
            throw new InventoryPreviewStaleException();
        }
    }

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
