package com.stockflow.backend.product;

import com.stockflow.backend.inventory.InventoryRepository;
import com.stockflow.backend.inventory.InventoryTransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.Comparator;
import java.util.List;
import com.stockflow.backend.common.PageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@Service
public class ProductService {
    private final ProductRepository products;
    private final InventoryRepository inventory;
    private final InventoryTransactionRepository transactions;

    public ProductService(ProductRepository products, InventoryRepository inventory,
                          InventoryTransactionRepository transactions) {
        this.products = products;
        this.inventory = inventory;
        this.transactions = transactions;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> list(String keyword, Boolean enabled, int page, int size) {
        PageRequest pageable = pageRequest(page, size, Sort.by("sku").ascending());
        return PageResponse.from(products.search(normalize(keyword), enabled, pageable), ProductResponse::from);
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        String sku = request.sku().trim();
        if (products.existsBySku(sku)) throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU 已存在");
        return ProductResponse.from(products.save(new Product(sku, request.name().trim(),
                request.unit().trim(), request.safetyStock())));
    }

    @Transactional
    public ProductResponse update(long id, ProductRequest request) {
        Product product = getForUpdate(id);
        String sku = request.sku().trim();
        if (products.existsBySkuAndIdNot(sku, id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU 已存在");
        if (!product.getUnit().equals(request.unit().trim()) && transactions.existsByProductId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "商品已有库存流水，不能修改计量单位");
        }
        product.update(sku, request.name().trim(), request.unit().trim(), request.safetyStock());
        return ProductResponse.from(product);
    }

    @Transactional
    public ProductResponse setEnabled(long id, boolean enabled) {
        Product product = getForUpdate(id);
        if (!enabled && inventory.existsByProductIdAndQuantityGreaterThan(id, java.math.BigDecimal.ZERO)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "商品仍有库存，不能停用");
        }
        product.setEnabled(enabled);
        return ProductResponse.from(product);
    }

    private Product getForUpdate(long id) {
        return products.findByIdForUpdate(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "商品不存在"));
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? "" : value.trim();
    }

    private static PageRequest pageRequest(int page, int size, Sort sort) {
        if (page < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码不能小于 0");
        if (size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "每页数量必须在 1 到 100 之间");
        }
        return PageRequest.of(page, size, sort);
    }
}
