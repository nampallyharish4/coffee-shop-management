package com.coffeeshop.service;

import com.coffeeshop.dto.InventoryItemDTO;
import com.coffeeshop.entity.InventoryItem;
import com.coffeeshop.exception.ResourceNotFoundException;
import com.coffeeshop.repository.InventoryItemRepository;
import com.coffeeshop.repository.InventoryUsageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private InventoryUsageRepository inventoryUsageRepository;

    @InjectMocks
    private InventoryService inventoryService;

    private InventoryItem item;

    @BeforeEach
    void setUp() {
        item = new InventoryItem();
        item.setId(7L);
        item.setName("Coffee Beans");
        item.setUnit("kg");
        item.setCurrentStock(new BigDecimal("4.50"));
        item.setReorderLevel(new BigDecimal("2.00"));
        item.setUnitPrice(new BigDecimal("18.00"));
    }

    @Test
    void addStockIncreasesCurrentStockAndReturnsUpdatedDto() {
        when(inventoryItemRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(item));
        when(inventoryItemRepository.save(any(InventoryItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InventoryItemDTO request = new InventoryItemDTO();
        request.setCurrentStock(new BigDecimal("1.25"));

        InventoryItemDTO result = inventoryService.addStock(7L, request);

        assertEquals(new BigDecimal("5.75"), result.getCurrentStock());
        assertEquals("Coffee Beans", result.getName());
        assertEquals(7L, result.getId());
        verify(inventoryItemRepository).save(item);
    }

    @Test
    void addStockRejectsNegativeQuantity() {
        InventoryItemDTO request = new InventoryItemDTO();
        request.setCurrentStock(new BigDecimal("-1.00"));
        assertThrows(IllegalArgumentException.class, () -> inventoryService.addStock(7L, request));
        verifyNoInteractions(inventoryItemRepository);
    }

    @Test
    void addStockThrowsWhenInventoryItemDoesNotExist() {
        when(inventoryItemRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());

        InventoryItemDTO request = new InventoryItemDTO();
        request.setCurrentStock(BigDecimal.ONE);

        assertThrows(ResourceNotFoundException.class,
                () -> inventoryService.addStock(404L, request));

        verify(inventoryItemRepository, never()).save(any(InventoryItem.class));
    }

    @Test
    void deleteInventoryItemDeletesExistingItem() {
        when(inventoryItemRepository.existsById(7L)).thenReturn(true);

        inventoryService.deleteInventoryItem(7L);

        verify(inventoryItemRepository).deleteById(7L);
    }

    @Test
    void deleteInventoryItemThrowsWhenItemDoesNotExist() {
        when(inventoryItemRepository.existsById(404L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class,
                () -> inventoryService.deleteInventoryItem(404L));

        verify(inventoryItemRepository, never()).deleteById(anyLong());
    }
}
