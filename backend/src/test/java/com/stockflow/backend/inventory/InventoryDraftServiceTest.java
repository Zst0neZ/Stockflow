package com.stockflow.backend.inventory;

import com.stockflow.backend.product.Product;
import com.stockflow.backend.product.ProductRepository;
import com.stockflow.backend.warehouse.Warehouse;
import com.stockflow.backend.warehouse.WarehouseRepository;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryDraftServiceTest {
    final ProductRepository products = mock(ProductRepository.class);
    final WarehouseRepository warehouses = mock(WarehouseRepository.class);
    ValidatorFactory factory;
    InventoryDraftService service;

    @BeforeEach
    void setup() {
        factory = Validation.buildDefaultValidatorFactory();
        service = new InventoryDraftService(products, warehouses, factory.getValidator());
        Product product = mock(Product.class);
        when(product.getId()).thenReturn(11L);
        when(product.getSku()).thenReturn("SKU-1");
        when(product.getName()).thenReturn("电脑");
        when(product.getUnit()).thenReturn("台");
        when(product.isEnabled()).thenReturn(true);
        Warehouse warehouse = mock(Warehouse.class);
        when(warehouse.getId()).thenReturn(22L);
        when(warehouse.getCode()).thenReturn("MEL-01");
        when(warehouse.isEnabled()).thenReturn(true);
        when(products.findBySku("SKU-1")).thenReturn(Optional.of(product));
        when(warehouses.findByCode("MEL-01")).thenReturn(Optional.of(warehouse));
    }

    @AfterEach void close() { factory.close(); }

    InventoryDraftService.Candidate candidate(TransactionType type, String quantity) {
        return new InventoryDraftService.Candidate("SKU-1", "MEL-01", type, new BigDecimal(quantity), "采购入库", null);
    }

    @Test void resolvesRealIdsWithoutWritingAndPreservesDecimalAndAdjustmentTarget() {
        var result = service.resolve(List.of(candidate(TransactionType.STOCK_IN, "12.500"),
                candidate(TransactionType.ADJUSTMENT, "0")));
        assertTrue(result.unresolvedItems().isEmpty());
        assertEquals(2, result.items().size());
        var operation = result.items().getFirst().operation();
        assertEquals(11L, operation.productId());
        assertEquals(22L, operation.warehouseId());
        assertEquals(new BigDecimal("12.500"), operation.quantity());
        assertEquals(BigDecimal.ZERO, result.items().getLast().operation().quantity());
        verify(products, never()).save(any());
        verify(warehouses, never()).save(any());
    }

    @Test void rejectsMissingReferencesAndOversizedBatchesBeforeLookup() {
        var empty = new InventoryDraftService.Candidate("", null, TransactionType.STOCK_IN, BigDecimal.ONE, "采购", null);
        assertFalse(service.resolve(List.of(empty)).unresolvedItems().isEmpty());
        assertFalse(service.resolve(java.util.Collections.nCopies(21, candidate(TransactionType.STOCK_IN, "1"))).unresolvedItems().isEmpty());
        verify(products, never()).findBySku(anyString());
        verify(warehouses, never()).findByCode(anyString());
    }

    @Test void rejectsInvalidQuantitiesAndMissingFields() {
        for (String quantity : List.of("0", "-1", "1.0001", "10000000000000000")) {
            var result = service.resolve(List.of(candidate(TransactionType.STOCK_OUT, quantity)));
            assertTrue(result.items().isEmpty());
            assertFalse(result.unresolvedItems().isEmpty());
        }
        var result = service.resolve(List.of(new InventoryDraftService.Candidate("SKU-1", "MEL-01", null, null, "", null)));
        assertFalse(result.unresolvedItems().isEmpty());
    }

    @Test void resolvesNaturalWarehouseNameAndExtractedSkuWithoutCheckingOriginalWording() {
        Product product = products.findBySku("SKU-1").orElseThrow();
        when(product.getSku()).thenReturn("DEMO-KEYBOARD");
        when(products.findBySku("DEMO-KEYBOARD")).thenReturn(Optional.of(product));
        Warehouse warehouse = warehouses.findByCode("MEL-01").orElseThrow();
        when(warehouse.getName()).thenReturn("墨尔本中心仓");
        when(warehouses.findDraftMatches(eq("墨尔本中心仓库"), any())).thenReturn(List.of(warehouse));
        var candidate = new InventoryDraftService.Candidate("DEMO-KEYBOARD", "墨尔本中心仓库", TransactionType.STOCK_IN,
                new BigDecimal("20"), "采购到货", null);
        var result = service.resolve(List.of(candidate));
        assertTrue(result.unresolvedItems().isEmpty());
        assertEquals("墨尔本中心仓", result.items().getFirst().warehouseName());
        assertEquals("MEL-01", result.items().getFirst().warehouseCode());
        assertEquals(new BigDecimal("20"), result.items().getFirst().operation().quantity());
        verify(warehouses).findDraftMatches("墨尔本中心仓库", org.springframework.data.domain.PageRequest.of(0, 2));
    }

    @Test void resolvesProductNamesAndDoesNotRequireRepeatedCodesForContextualSuggestions() {
        Product product = products.findBySku("SKU-1").orElseThrow();
        when(products.findDraftMatches(eq("电脑"), any())).thenReturn(List.of(product));
        var candidate = new InventoryDraftService.Candidate("电脑", "MEL-01", TransactionType.STOCK_IN,
                new BigDecimal("30"), "采购", null);
        var result = service.resolve(List.of(candidate));
        assertTrue(result.unresolvedItems().isEmpty());
        assertEquals(11L, result.items().getFirst().operation().productId());
        assertEquals(new BigDecimal("30"), result.items().getFirst().operation().quantity());
    }

    @Test void ambiguousNamesRequireSelectionInsteadOfChoosingFirstMatch() {
        Product product = products.findBySku("SKU-1").orElseThrow();
        Product secondProduct = mock(Product.class);
        when(secondProduct.getSku()).thenReturn("SKU-2");
        when(products.findDraftMatches(eq("电脑"), any())).thenReturn(List.of(product, secondProduct));
        Warehouse warehouse = warehouses.findByCode("MEL-01").orElseThrow();
        Warehouse secondWarehouse = mock(Warehouse.class);
        when(secondWarehouse.getCode()).thenReturn("MEL-02");
        when(warehouses.findDraftMatches(eq("墨尔本"), any())).thenReturn(List.of(warehouse, secondWarehouse));
        var candidate = new InventoryDraftService.Candidate("电脑", "墨尔本", TransactionType.STOCK_IN,
                BigDecimal.ONE, "采购", null);
        var result = service.resolve(List.of(candidate));
        assertTrue(result.items().isEmpty());
        assertTrue(result.unresolvedItems().getFirst().contains("SKU-1"));
        assertTrue(result.unresolvedItems().getFirst().contains("SKU-2"));
        assertTrue(result.unresolvedItems().getFirst().contains("MEL-01"));
        assertTrue(result.unresolvedItems().getFirst().contains("MEL-02"));
    }

    @Test void missingWarehouseDoesNotBlameExistingProduct() {
        when(warehouses.findByCode("MEL-01")).thenReturn(Optional.empty());
        var result = service.resolve(List.of(candidate(TransactionType.STOCK_IN, "1")));
        assertTrue(result.items().isEmpty());
        assertEquals(List.of("第 1 条：未找到仓库「MEL-01」，请补充名称或编码"), result.unresolvedItems());
    }

    @Test void missingProductDoesNotBlameExistingWarehouse() {
        when(products.findBySku("SKU-1")).thenReturn(Optional.empty());
        var result = service.resolve(List.of(candidate(TransactionType.STOCK_IN, "1")));
        assertEquals(List.of("第 1 条：未找到商品「SKU-1」，请补充名称或 SKU"), result.unresolvedItems());
    }

    @Test void disabledReferencesAreDistinguishedFromMissingOnes() {
        Product product = products.findBySku("SKU-1").orElseThrow();
        when(product.isEnabled()).thenReturn(false);
        var result = service.resolve(List.of(candidate(TransactionType.STOCK_IN, "1")));
        assertEquals(List.of("第 1 条：商品 SKU「SKU-1」已停用"), result.unresolvedItems());
        when(product.isEnabled()).thenReturn(true);
        when(warehouses.findByCode("MEL-01").orElseThrow().isEnabled()).thenReturn(false);
        result = service.resolve(List.of(candidate(TransactionType.STOCK_IN, "1")));
        assertEquals(List.of("第 1 条：仓库编码「MEL-01」已停用"), result.unresolvedItems());
    }

    @Test void missingDemoCodesReportBothExactProblemsWithoutCreatingData() {
        when(warehouses.findByCode("MEL-01")).thenReturn(Optional.empty());
        var candidate = new InventoryDraftService.Candidate("LAPTOP-001", "MEL-01", TransactionType.STOCK_IN,
                new BigDecimal("20"), "采购", null);
        var result = service.resolve(List.of(candidate));
        assertTrue(result.items().isEmpty());
        assertEquals(List.of("第 1 条：未找到商品「LAPTOP-001」，请补充名称或 SKU；未找到仓库「MEL-01」，请补充名称或编码"), result.unresolvedItems());
        verify(products, never()).save(any());
        verify(warehouses, never()).save(any());
    }
}
