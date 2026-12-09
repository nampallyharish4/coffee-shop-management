package com.coffeeshop.service;

import com.coffeeshop.dto.InventoryItemDTO;
import com.coffeeshop.entity.InventoryItem;
import com.coffeeshop.repository.InventoryItemRepository;
import com.coffeeshop.repository.InventoryUsageRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {
    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private InventoryUsageRepository inventoryUsageRepository;

    @InjectMocks
    private InventoryService inventoryService;

    @Test
    void addStockUpdatesQuantityAndStockFlags() {
        InventoryItem item = new InventoryItem();
        item.setId(11L);
        item.setName("Espresso beans");
        item.setUnit("kg");
        item.setCurrentStock(new BigDecimal("2.00"));
        item.setReorderLevel(new BigDecimal("5.00"));
        when(inventoryItemRepository.findById(11L)).thenReturn(Optional.of(item));
        when(inventoryItemRepository.save(same(item))).thenReturn(item);

        InventoryItemDTO request = new InventoryItemDTO();
        request.setCurrentStock(new BigDecimal("4.00"));

        InventoryItemDTO result = inventoryService.addStock(11L, request);

        assertEquals(0, new BigDecimal("6.00").compareTo(result.getCurrentStock()));
        assertFalse(result.getLowStock());
        assertFalse(result.getOutOfStock());
        verify(inventoryItemRepository).save(same(item));
    }
}
