package com.stockflow.backend.inventory;

import com.stockflow.backend.product.ProductRepository;
import com.stockflow.backend.user.UserRepository;
import com.stockflow.backend.warehouse.Warehouse;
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

class InventorySearchTest {
    final InventoryRepository inventory = mock(InventoryRepository.class);
    final WarehouseRepository warehouses = mock(WarehouseRepository.class);
    final InventoryService service = new InventoryService(inventory, mock(InventoryTransactionRepository.class),
            mock(ProductRepository.class), warehouses, mock(UserRepository.class));

    Warehouse warehouse(String code, String name, boolean enabled) {
        Warehouse result = mock(Warehouse.class);
        when(result.getId()).thenReturn(22L);
        when(result.getCode()).thenReturn(code);
        when(result.getName()).thenReturn(name);
        when(result.isEnabled()).thenReturn(enabled);
        return result;
    }

    @Test void normalizesInchesAndKeepsWarehouseLowStockAndPagination() {
        Warehouse mel = warehouse("DEMO-MEL", "墨尔本中心仓", true);
        when(warehouses.findDraftMatches(eq("墨尔本中心仓库"), any())).thenReturn(List.of(mel));
        InventoryView row = mock(InventoryView.class);
        when(row.getSku()).thenReturn("DEMO-MONITOR-27");
        when(row.getProductName()).thenReturn("27 英寸显示器");
        when(row.getQuantity()).thenReturn(BigDecimal.ZERO);
        when(inventory.searchForAi(eq("27寸"), eq("显示器"), eq(""), eq(22L), eq(true), any())).thenAnswer(call -> {
            Pageable page = call.getArgument(5);
            assertEquals(20, page.getPageSize());
            assertEquals(1, page.getPageNumber());
            return new PageImpl<>(List.of(row), page, 21);
        });
        var result = service.searchInventory("２７英寸 显示器", "墨尔本中心仓库", true, 1);
        assertEquals("FOUND", result.status());
        assertEquals("DEMO-MONITOR-27", result.inventory().content().getFirst().sku());
        assertEquals(BigDecimal.ZERO, result.inventory().content().getFirst().quantity());
        assertEquals(2, result.inventory().totalPages());
        verify(inventory).searchForAi(eq("27寸"), eq("显示器"), eq(""), eq(22L), eq(true), any());
        verifyNoMoreInteractions(inventory);
    }

    @Test void ambiguousMissingAndDisabledWarehousesNeverExpandToAllWarehouses() {
        Warehouse first = warehouse("MEL-1", "墨尔本中心仓", true);
        Warehouse second = warehouse("MEL-2", "墨尔本备用仓", true);
        when(warehouses.findDraftMatches(eq("墨尔本"), any())).thenReturn(List.of(first, second));
        var ambiguous = service.searchInventory("显示器", "墨尔本", false, 0);
        assertEquals("AMBIGUOUS_WAREHOUSE", ambiguous.status());
        assertEquals(2, ambiguous.warehouseCandidates().size());
        assertEquals("WAREHOUSE_NOT_FOUND", service.searchInventory("显示器", "不存在", false, 0).status());
        Warehouse disabled = warehouse("OFF", "停用仓", false);
        when(warehouses.findByCode("OFF")).thenReturn(Optional.of(disabled));
        assertEquals("WAREHOUSE_DISABLED", service.searchInventory("显示器", "OFF", false, 0).status());
        verifyNoInteractions(inventory);
    }

    @Test void noMatchIsNotReportedAsZeroStockAndWildcardsStayLiteral() {
        when(inventory.searchForAi(eq("%_"), eq(""), eq(""), isNull(), eq(false), any())).thenReturn(new PageImpl<>(List.of()));
        var result = service.searchInventory("%_", "", false, 0);
        assertEquals("NO_MATCH", result.status());
        assertTrue(result.message().contains("不代表库存为0"));
        assertTrue(result.inventory().content().isEmpty());
    }

    @Test void blankKeywordCanListProductsWithinOneWarehouse() {
        Warehouse mel = warehouse("MEL", "中心仓", true);
        when(warehouses.findByCode("MEL")).thenReturn(Optional.of(mel));
        when(inventory.searchForAi(eq(""), eq(""), eq(""), eq(22L), eq(false), any())).thenReturn(new PageImpl<>(List.of()));
        service.searchInventory("", "MEL", false, 0);
        verify(inventory).searchForAi(eq(""), eq(""), eq(""), eq(22L), eq(false), any());
    }

    @Test void invalidInputsDoNotQueryStock() {
        assertEquals("INVALID_QUERY", service.searchInventory("x".repeat(101), "", false, 0).status());
        assertEquals("INVALID_QUERY", service.searchInventory("a b c d", "", false, 0).status());
        assertThrows(ResponseStatusException.class, () -> service.searchInventory("显示器", "", false, -1));
        verifyNoInteractions(inventory, warehouses);
    }

    @Test void returnsClearlyLabeledApproximateCandidatesWhenFullKeywordsDoNotMatch() {
        Warehouse mel = warehouse("DEMO-MEL", "墨尔本中心仓", true);
        when(warehouses.findByCode("DEMO-MEL")).thenReturn(Optional.of(mel));
        when(inventory.searchForAi(eq("28寸"), eq("显示器"), eq(""), eq(22L), eq(true), any())).thenReturn(new PageImpl<>(List.of()));
        InventoryView row = mock(InventoryView.class);
        when(row.getSku()).thenReturn("DEMO-MONITOR-27");
        when(row.getProductName()).thenReturn("27 英寸显示器");
        when(inventory.searchNearForAi(eq("28|8寸|显示|示器"), eq(22L), eq(true), any())).thenReturn(new PageImpl<>(List.of(row)));
        var result = service.searchInventory("28寸 显示器", "DEMO-MEL", true, 0);
        assertEquals("APPROXIMATE_MATCH", result.status());
        assertEquals("27 英寸显示器", result.inventory().content().getFirst().productName());
        assertTrue(result.message().contains("不代表完全符合原条件"));
        verify(inventory).searchNearForAi(eq("28|8寸|显示|示器"), eq(22L), eq(true), any());
    }
}
