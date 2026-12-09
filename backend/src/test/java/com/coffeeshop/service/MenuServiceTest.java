package com.coffeeshop.service;

import com.coffeeshop.dto.MenuItemDTO;
import com.coffeeshop.entity.Category;
import com.coffeeshop.entity.InventoryItem;
import com.coffeeshop.entity.MenuItem;
import com.coffeeshop.exception.ResourceNotFoundException;
import com.coffeeshop.repository.CategoryRepository;
import com.coffeeshop.repository.InventoryItemRepository;
import com.coffeeshop.repository.MenuItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MenuServiceTest {
    @Mock private MenuItemRepository menuItemRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private InventoryItemRepository inventoryItemRepository;
    @InjectMocks private MenuService menuService;

    private Category category() {
        return new Category(3L, "Coffee", "Coffee drinks");
    }

    private MenuItem menuItem() {
        MenuItem item = new MenuItem();
        item.setId(8L);
        item.setName("Latte");
        item.setCategory(category());
        item.setPrice(new BigDecimal("4.50"));
        item.setDescription("Milk coffee");
        item.setImageUrl("latte.png");
        item.setActive(true);
        return item;
    }

    private MenuItemDTO dto() {
        MenuItemDTO dto = new MenuItemDTO();
        dto.setName("Latte");
        dto.setCategoryId(3L);
        dto.setPrice(new BigDecimal("4.50"));
        dto.setDescription("Milk coffee");
        dto.setImageUrl("latte.png");
        return dto;
    }

    @Test
    void getAllMenuItemsMapsEntityFieldsToDtos() {
        when(menuItemRepository.findAll()).thenReturn(List.of(menuItem()));

        MenuItemDTO result = menuService.getAllMenuItems().get(0);

        assertEquals(8L, result.getId());
        assertEquals("Latte", result.getName());
        assertEquals(3L, result.getCategoryId());
        assertEquals("Coffee", result.getCategoryName());
        assertEquals(new BigDecimal("4.50"), result.getPrice());
        assertTrue(result.getActive());
    }

    @Test
    void getActiveMenuItemsUsesActiveRepositoryQuery() {
        when(menuItemRepository.findByActiveTrue()).thenReturn(List.of(menuItem()));

        assertEquals("Latte", menuService.getActiveMenuItems().get(0).getName());

        verify(menuItemRepository).findByActiveTrue();
        verify(menuItemRepository, never()).findAll();
    }

    @Test
    void getMenuItemByIdThrowsWhenMissing() {
        when(menuItemRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> menuService.getMenuItemById(404L));
    }

    @Test
    void createMenuItemDefaultsActiveToTrueAndResolvesCategory() {
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(category()));
        when(menuItemRepository.save(any(MenuItem.class))).thenAnswer(invocation -> {
            MenuItem saved = invocation.getArgument(0);
            saved.setId(8L);
            return saved;
        });

        MenuItemDTO result = menuService.createMenuItem(dto());

        assertEquals("Latte", result.getName());
        assertEquals(3L, result.getCategoryId());
        assertTrue(result.getActive());
        verify(menuItemRepository, times(2)).save(any(MenuItem.class));
    }

    @Test
    void createMenuItemThrowsWhenCategoryDoesNotExist() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());
        MenuItemDTO request = dto();
        request.setCategoryId(99L);

        assertThrows(ResourceNotFoundException.class, () -> menuService.createMenuItem(request));

        verify(menuItemRepository, never()).save(any(MenuItem.class));
    }

    @Test
    void updateMenuItemChangesFieldsAndCanDeactivateItem() {
        MenuItem existing = menuItem();
        MenuItemDTO request = dto();
        request.setName("Iced Latte");
        request.setActive(false);
        when(menuItemRepository.findById(8L)).thenReturn(Optional.of(existing));
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(category()));
        when(menuItemRepository.save(any(MenuItem.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MenuItemDTO result = menuService.updateMenuItem(8L, request);

        assertEquals("Iced Latte", result.getName());
        assertFalse(result.getActive());
        verify(menuItemRepository).save(existing);
    }

    @Test
    void updateMenuItemRejectsUnknownIngredientIdInsteadOfCreatingReplacement() {
        MenuItemDTO request = dto();
        MenuItemDTO.IngredientDTO ingredient = new MenuItemDTO.IngredientDTO();
        ingredient.setInventoryItemId(99L);
        ingredient.setInventoryItemName("Milk");
        ingredient.setQuantityRequired(BigDecimal.ONE);
        request.setIngredients(List.of(ingredient));
        when(menuItemRepository.findById(8L)).thenReturn(Optional.of(menuItem()));
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(category()));
        when(inventoryItemRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> menuService.updateMenuItem(8L, request));
        verify(inventoryItemRepository, never()).save(any(InventoryItem.class));
    }

    @Test
    void updateMenuItemSupportsNewIngredientByName() {
        MenuItemDTO request = dto();
        MenuItemDTO.IngredientDTO ingredient = new MenuItemDTO.IngredientDTO();
        ingredient.setInventoryItemName("Milk");
        ingredient.setQuantityRequired(BigDecimal.ONE);
        request.setIngredients(List.of(ingredient));
        when(menuItemRepository.findById(8L)).thenReturn(Optional.of(menuItem()));
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(category()));
        when(inventoryItemRepository.findByName("Milk")).thenReturn(Optional.empty());
        when(inventoryItemRepository.save(any(InventoryItem.class))).thenAnswer(invocation -> {
            InventoryItem item = invocation.getArgument(0);
            item.setId(12L);
            return item;
        });
        when(menuItemRepository.save(any(MenuItem.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MenuItemDTO result = menuService.updateMenuItem(8L, request);
        assertEquals(12L, result.getIngredients().get(0).getInventoryItemId());
        assertEquals("Milk", result.getIngredients().get(0).getInventoryItemName());
    }

    @Test
    void deleteMenuItemDeletesExistingItem() {
        when(menuItemRepository.existsById(8L)).thenReturn(true);

        menuService.deleteMenuItem(8L);

        verify(menuItemRepository).deleteById(8L);
    }

    @Test
    void deleteMenuItemThrowsWhenMissing() {
        when(menuItemRepository.existsById(404L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> menuService.deleteMenuItem(404L));

        verify(menuItemRepository, never()).deleteById(anyLong());
    }

    @Test
    void dtoIncludesIngredientDetails() {
        MenuItem item = menuItem();
        InventoryItem inventory = new InventoryItem();
        inventory.setId(12L);
        inventory.setName("Whole Milk");
        inventory.setUnit("ml");
        com.coffeeshop.entity.MenuIngredient ingredient = new com.coffeeshop.entity.MenuIngredient();
        ingredient.setInventoryItem(inventory);
        ingredient.setQuantityRequired(new BigDecimal("150"));
        item.getIngredients().add(ingredient);
        when(menuItemRepository.findById(8L)).thenReturn(Optional.of(item));

        MenuItemDTO result = menuService.getMenuItemById(8L);

        assertEquals(1, result.getIngredients().size());
        assertEquals(12L, result.getIngredients().get(0).getInventoryItemId());
        assertEquals("Whole Milk", result.getIngredients().get(0).getInventoryItemName());
        assertEquals("ml", result.getIngredients().get(0).getUnit());
        assertEquals(new BigDecimal("150"), result.getIngredients().get(0).getQuantityRequired());
    }
}
