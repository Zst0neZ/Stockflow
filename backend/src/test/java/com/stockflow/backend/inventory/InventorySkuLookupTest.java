package com.stockflow.backend.inventory;

import com.stockflow.backend.product.Product;
import com.stockflow.backend.product.ProductRepository;
import com.stockflow.backend.user.UserRepository;
import com.stockflow.backend.warehouse.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class InventorySkuLookupTest {
    final InventoryRepository inventory = mock(InventoryRepository.class);
    final ProductRepository products = mock(ProductRepository.class);
    final InventoryService service = new InventoryService(inventory, mock(InventoryTransactionRepository.class),
            products, mock(WarehouseRepository.class), mock(UserRepository.class));

    @Test
    void exactSkuUsesBoundedReadAndPreservesZeroStock() {
        when(products.findBySku("SKU-1")).thenReturn(Optional.of(new Product("SKU-1", "电脑", "台", BigDecimal.TEN)));
        InventoryView row = mock(InventoryView.class);
        when(row.getSku()).thenReturn("SKU-1");
        when(row.getWarehouseCode()).thenReturn("MEL-01");
        when(row.getQuantity()).thenReturn(BigDecimal.ZERO);
        when(row.getSafetyStock()).thenReturn(BigDecimal.TEN);
        when(row.getLowStock()).thenReturn(true);
        when(inventory.searchByExactSku(eq("SKU-1"), any(Pageable.class))).thenAnswer(call -> {
            Pageable page = call.getArgument(1);
            assertEquals(20, page.getPageSize());
            return new PageImpl<>(List.of(row), page, 21);
        });
        var result = service.lookupSku(" SKU-1 ", 0);
        assertEquals("FOUND", result.status());
        assertEquals(BigDecimal.ZERO, result.inventory().content().getFirst().quantity());
        assertEquals(21, result.inventory().totalElements());
        assertEquals(2, result.inventory().totalPages());
        verify(inventory).searchByExactSku(eq("SKU-1"), any(Pageable.class));
        verifyNoMoreInteractions(inventory);
    }

    @Test
    void missingOrDisabledProductDoesNotQueryStock() {
        when(products.findBySku("UNKNOWN")).thenReturn(Optional.empty());
        assertEquals("NOT_FOUND", service.lookupSku("UNKNOWN", 0).status());
        var disabled = new Product("OFF", "停用商品", "件", BigDecimal.ZERO);
        disabled.setEnabled(false);
        when(products.findBySku("OFF")).thenReturn(Optional.of(disabled));
        assertEquals("DISABLED", service.lookupSku("OFF", 0).status());
        verifyNoInteractions(inventory);
    }

    @Test
    void invalidSkuOrPageIsRejectedBeforeDatabaseAccess() {
        for (String sku : new String[]{null, " ", "x".repeat(65)}) {
            assertThrows(ResponseStatusException.class, () -> service.lookupSku(sku, 0));
        }
        assertThrows(ResponseStatusException.class, () -> service.lookupSku("SKU-1", -1));
        verifyNoInteractions(products, inventory);
    }
}
