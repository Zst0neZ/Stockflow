package com.stockflow.backend.inventory;

import com.stockflow.backend.product.ProductRepository;
import com.stockflow.backend.warehouse.WarehouseRepository;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;

/** Resolves model suggestions through business services; never writes inventory. */
@Service
public class InventoryDraftService {
    private final ProductRepository products;
    private final WarehouseRepository warehouses;
    private final Validator validator;

    public InventoryDraftService(ProductRepository products, WarehouseRepository warehouses, Validator validator) {
        this.products = products;
        this.warehouses = warehouses;
        this.validator = validator;
    }

    public record Candidate(String sku, String warehouseCode, TransactionType type,
                            BigDecimal quantity, String reason, String note) {}
    public record Item(InventoryOperationRequest operation, String sku, String productName,
                       String unit, String warehouseCode, String warehouseName) {}
    public record Draft(List<Item> items, List<String> unresolvedItems) {}

    @Transactional(readOnly = true)
    public Draft resolve(List<Candidate> candidates) {
        if (candidates == null || candidates.isEmpty() || candidates.size() > 20) {
            return new Draft(List.of(), List.of("每次需要提供 1 到 20 条操作"));
        }
        var items = new ArrayList<Item>();
        var unresolved = new ArrayList<String>();
        for (int i = 0; i < candidates.size(); i++) {
            Candidate candidate = candidates.get(i);
            String label = "第 " + (i + 1) + " 条：";
            if (candidate == null || !hasReference(candidate.sku()) || !hasReference(candidate.warehouseCode())) {
                unresolved.add(label + "请补充商品和仓库，可提供名称或编码");
                continue;
            }
            String productReference = candidate.sku().trim();
            String warehouseReference = candidate.warehouseCode().trim();
            var exactProduct = products.findBySku(productReference);
            var productMatches = exactProduct.isPresent() ? List.of(exactProduct.get())
                    : products.findDraftMatches(productReference, PageRequest.of(0, 2));
            var exactWarehouse = warehouses.findByCode(warehouseReference);
            var warehouseMatches = exactWarehouse.isPresent() ? List.of(exactWarehouse.get())
                    : warehouses.findDraftMatches(warehouseReference, PageRequest.of(0, 2));
            var product = productMatches.size() == 1 ? productMatches.getFirst() : null;
            var warehouse = warehouseMatches.size() == 1 ? warehouseMatches.getFirst() : null;
            var referenceErrors = new ArrayList<String>();
            if (productMatches.size() > 1) referenceErrors.add("商品「" + productReference + "」匹配到多个记录，请选择 SKU："
                    + String.join("、", productMatches.stream().map(p -> p.getSku() + "（" + p.getName() + "）").toList()) + "；可能还有其他匹配");
            else if (product == null) referenceErrors.add("未找到商品「" + productReference + "」，请补充名称或 SKU");
            else if (!product.isEnabled()) referenceErrors.add("商品 SKU「" + product.getSku() + "」已停用");
            if (warehouseMatches.size() > 1) referenceErrors.add("仓库「" + warehouseReference + "」匹配到多个记录，请选择编码："
                    + String.join("、", warehouseMatches.stream().map(w -> w.getCode() + "（" + w.getName() + "）").toList()) + "；可能还有其他匹配");
            else if (warehouse == null) referenceErrors.add("未找到仓库「" + warehouseReference + "」，请补充名称或编码");
            else if (!warehouse.isEnabled()) referenceErrors.add("仓库编码「" + warehouse.getCode() + "」已停用");
            if (!referenceErrors.isEmpty()) {
                unresolved.add(label + String.join("；", referenceErrors));
                continue;
            }
            var operation = new InventoryOperationRequest(UUID.randomUUID(), candidate.type(), product.getId(),
                    warehouse.getId(), candidate.quantity(), candidate.reason(), candidate.note(), null);
            var violations = validator.validate(operation);
            if (!violations.isEmpty()) {
                unresolved.add(label + violations.stream().map(v -> v.getMessage()).sorted().findFirst().orElse("操作无效"));
                continue;
            }
            if (candidate.type() != TransactionType.ADJUSTMENT && candidate.quantity().signum() <= 0) {
                unresolved.add(label + "入库和出库数量必须大于 0");
                continue;
            }
            items.add(new Item(operation, product.getSku(), product.getName(), product.getUnit(),
                    warehouse.getCode(), warehouse.getName()));
        }
        return new Draft(List.copyOf(items), List.copyOf(unresolved));
    }

    private static boolean hasReference(String reference) {
        return reference != null && !reference.isBlank() && reference.trim().length() <= 100;
    }
}
