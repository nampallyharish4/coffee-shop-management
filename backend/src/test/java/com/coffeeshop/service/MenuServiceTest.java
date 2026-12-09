package com.coffeeshop.service;

import com.coffeeshop.dto.MenuItemDTO;
import com.coffeeshop.entity.Category;
import com.coffeeshop.entity.InventoryItem;
import com.coffeeshop.entity.MenuIngredient;
import com.coffeeshop.entity.MenuItem;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MenuServiceTest {
    @Mock
    private MenuItemRepository menuItemRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @InjectMocks
    private MenuService menuService;

    @Test
    void getActiveMenuItemsUsesDetailedFetchAndMapsIngredients() {
        Category category = new Category();
        category.setId(4L);
        category.setName("Coffee");

        InventoryItem inventoryItem = new InventoryItem();
        inventoryItem.setId(11L);
        inventoryItem.setName("Coffee beans");
        inventoryItem.setUnit("kg");

        MenuItem menuItem = new MenuItem();
        menuItem.setId(7L);
        menuItem.setName("Espresso");
        menuItem.setCategory(category);
        menuItem.setPrice(new BigDecimal("4.00"));
        menuItem.setActive(true);

        MenuIngredient ingredient = new MenuIngredient();
        ingredient.setMenuItem(menuItem);
        ingredient.setInventoryItem(inventoryItem);
        ingredient.setQuantityRequired(new BigDecimal("0.02"));
        menuItem.setIngredients(List.of(ingredient));

        when(menuItemRepository.findWithDetailsByActiveTrue()).thenReturn(List.of(menuItem));

        List<MenuItemDTO> results = menuService.getActiveMenuItems();

        assertEquals(1, results.size());
        assertEquals("Coffee", results.get(0).getCategoryName());
        assertEquals("Coffee beans", results.get(0).getIngredients().get(0).getInventoryItemName());
        assertEquals("kg", results.get(0).getIngredients().get(0).getUnit());
        verify(menuItemRepository).findWithDetailsByActiveTrue();
        verify(menuItemRepository, never()).findByActiveTrue();
    }
}
