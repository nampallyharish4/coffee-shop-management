package com.coffeeshop.service;

import com.coffeeshop.dto.InventoryItemDTO;
import com.coffeeshop.dto.MenuItemDTO;
import com.coffeeshop.entity.Category;
import com.coffeeshop.entity.InventoryItem;
import com.coffeeshop.entity.MenuIngredient;
import com.coffeeshop.entity.MenuItem;
import com.coffeeshop.repository.CategoryRepository;
import com.coffeeshop.repository.InventoryItemRepository;
import com.coffeeshop.repository.InventoryUsageRepository;
import com.coffeeshop.repository.MenuItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = MenuServiceCachingTest.CacheTestConfiguration.class)
class MenuServiceCachingTest {
    @Autowired
    private MenuService menuService;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private MenuItemRepository menuItemRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private InventoryItemRepository inventoryItemRepository;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void clearCacheAndMocks() {
        cacheManager.getCache("menuItems").clear();
        reset(menuItemRepository);
        reset(categoryRepository);
        reset(inventoryItemRepository);
    }

    @Test
    void repeatedActiveMenuReadsUseCachedResult() {
        MenuItem menuItem = menuItem();
        when(menuItemRepository.findWithDetailsByActiveTrue()).thenReturn(List.of(menuItem));

        List<MenuItemDTO> firstResult = menuService.getActiveMenuItems();
        List<MenuItemDTO> secondResult = menuService.getActiveMenuItems();

        assertSame(firstResult, secondResult);
        verify(menuItemRepository, times(1)).findWithDetailsByActiveTrue();
    }

    @Test
    void updatingMenuItemEvictsCachedReadResults() {
        MenuItem menuItem = menuItem();
        when(menuItemRepository.findAllWithDetails()).thenReturn(List.of(menuItem));
        when(menuItemRepository.findWithDetailsByActiveTrue()).thenReturn(List.of(menuItem));
        when(menuItemRepository.findWithDetailsById(7L)).thenReturn(Optional.of(menuItem));
        when(menuItemRepository.findById(7L)).thenReturn(Optional.of(menuItem));
        when(categoryRepository.findById(4L)).thenReturn(Optional.of(menuItem.getCategory()));
        when(menuItemRepository.save(same(menuItem))).thenReturn(menuItem);

        menuService.getAllMenuItems();
        menuService.getActiveMenuItems();
        menuService.getMenuItemById(7L);

        MenuItemDTO update = new MenuItemDTO();
        update.setName("Updated espresso");
        update.setCategoryId(4L);
        update.setPrice(new BigDecimal("4.50"));
        update.setActive(true);
        menuService.updateMenuItem(7L, update);

        assertEquals("Updated espresso", menuService.getMenuItemById(7L).getName());
        menuService.getAllMenuItems();
        menuService.getActiveMenuItems();

        verify(menuItemRepository, times(2)).findAllWithDetails();
        verify(menuItemRepository, times(2)).findWithDetailsByActiveTrue();
        verify(menuItemRepository, times(2)).findWithDetailsById(7L);
    }

    @Test
    void updatingInventoryItemEvictsCachedMenuDetails() {
        MenuItem menuItem = menuItem();
        when(menuItemRepository.findWithDetailsByActiveTrue()).thenReturn(List.of(menuItem));

        assertEquals("Coffee beans", menuService.getActiveMenuItems().get(0)
                .getIngredients().get(0).getInventoryItemName());

        InventoryItem inventoryItem = menuItem.getIngredients().get(0).getInventoryItem();
        when(inventoryItemRepository.findById(11L)).thenReturn(Optional.of(inventoryItem));
        when(inventoryItemRepository.save(same(inventoryItem))).thenReturn(inventoryItem);
        InventoryItemDTO update = new InventoryItemDTO();
        update.setName("Roasted beans");
        update.setUnit("kg");
        update.setCurrentStock(new BigDecimal("5.00"));
        update.setReorderLevel(new BigDecimal("1.00"));

        inventoryService.updateInventoryItem(11L, update);

        assertEquals("Roasted beans", menuService.getActiveMenuItems().get(0)
                .getIngredients().get(0).getInventoryItemName());
        verify(menuItemRepository, times(2)).findWithDetailsByActiveTrue();
    }

    private MenuItem menuItem() {
        Category category = new Category();
        category.setId(4L);
        category.setName("Coffee");

        InventoryItem inventoryItem = new InventoryItem();
        inventoryItem.setId(11L);
        inventoryItem.setName("Coffee beans");
        inventoryItem.setUnit("kg");
        inventoryItem.setCurrentStock(new BigDecimal("5.00"));
        inventoryItem.setReorderLevel(new BigDecimal("1.00"));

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

        return menuItem;
    }

    @Configuration
    @EnableCaching
    @Import({MenuService.class, InventoryService.class})
    static class CacheTestConfiguration {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager("menuItems");
        }

        @Bean
        MenuItemRepository menuItemRepository() {
            return mock(MenuItemRepository.class);
        }

        @Bean
        CategoryRepository categoryRepository() {
            return mock(CategoryRepository.class);
        }

        @Bean
        InventoryItemRepository inventoryItemRepository() {
            return mock(InventoryItemRepository.class);
        }

        @Bean
        InventoryUsageRepository inventoryUsageRepository() {
            return mock(InventoryUsageRepository.class);
        }
    }
}
