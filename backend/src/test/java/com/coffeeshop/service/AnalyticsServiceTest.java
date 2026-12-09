package com.coffeeshop.service;

import com.coffeeshop.entity.Order;
import com.coffeeshop.repository.InventoryUsageRepository;
import com.coffeeshop.repository.OrderItemRepository;
import com.coffeeshop.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {
    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private InventoryUsageRepository inventoryUsageRepository;

    @InjectMocks
    private AnalyticsService analyticsService;

    @Test
    void salesSummaryUsesDatabaseAggregate() {
        when(orderRepository.findSalesSummary(
                any(LocalDateTime.class), any(LocalDateTime.class), eq(Order.OrderStatus.COMPLETED)))
                .thenReturn(new Object[]{new BigDecimal("25.50"), 2L});

        Map<String, Object> summary = analyticsService.getSalesSummary("daily");

        assertEquals(new BigDecimal("25.50"), summary.get("totalRevenue"));
        assertEquals(2L, summary.get("orderCount"));
        assertEquals(new BigDecimal("12.75"), summary.get("averageOrderValue"));
        verify(orderRepository, never()).findByDateRange(
                any(LocalDateTime.class), any(LocalDateTime.class));
    }

    @Test
    void salesSummaryReturnsZerosWhenNoOrdersMatch() {
        when(orderRepository.findSalesSummary(
                any(LocalDateTime.class), any(LocalDateTime.class), eq(Order.OrderStatus.COMPLETED)))
                .thenReturn(new Object[]{null, 0L});

        Map<String, Object> summary = analyticsService.getSalesSummary("daily");

        assertEquals(BigDecimal.ZERO, summary.get("totalRevenue"));
        assertEquals(0L, summary.get("orderCount"));
        assertEquals(BigDecimal.ZERO, summary.get("averageOrderValue"));
    }

    @Test
    void topSellingItemsLimitsRowsInDatabaseQuery() {
        when(orderItemRepository.findTopSellingItems(
                any(LocalDateTime.class), any(LocalDateTime.class), eq(PageRequest.of(0, 10))))
                .thenReturn(Collections.singletonList(new Object[]{"Espresso", 7L}));

        List<Map<String, Object>> items = analyticsService.getTopSellingItems("weekly");

        assertEquals(1, items.size());
        assertEquals("Espresso", items.get(0).get("itemName"));
        assertEquals(7L, items.get(0).get("totalQuantity"));
    }

    @Test
    void staffPerformanceUsesDatabaseAggregate() {
        when(orderRepository.findStaffPerformanceByDateRange(
                any(LocalDateTime.class), any(LocalDateTime.class), eq(Order.OrderStatus.COMPLETED)))
                .thenReturn(Collections.singletonList(
                        new Object[]{3L, "Test Cashier", 2L, new BigDecimal("25.50")}));

        List<Map<String, Object>> performance = analyticsService.getStaffPerformance("monthly");

        assertEquals(1, performance.size());
        assertEquals(3L, performance.get(0).get("userId"));
        assertEquals("Test Cashier", performance.get(0).get("userName"));
        assertEquals(2L, performance.get(0).get("orderCount"));
        assertEquals(new BigDecimal("25.50"), performance.get(0).get("totalRevenue"));
        verify(orderRepository, never()).findByDateRange(
                any(LocalDateTime.class), any(LocalDateTime.class));
    }
}
