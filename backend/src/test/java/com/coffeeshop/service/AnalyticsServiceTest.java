package com.coffeeshop.service;

import com.coffeeshop.entity.Order;
import com.coffeeshop.entity.User;
import com.coffeeshop.repository.InventoryUsageRepository;
import com.coffeeshop.repository.OrderItemRepository;
import com.coffeeshop.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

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
    void salesSummaryCountsOnlyCompletedOrdersAndCalculatesAverage() {
        when(orderRepository.findByDateRange(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.of(
                        order(Order.OrderStatus.COMPLETED, "10.00", 1L, "Asha"),
                        order(Order.OrderStatus.COMPLETED, "15.00", 2L, "Ravi"),
                        order(Order.OrderStatus.CANCELLED, "90.00", 1L, "Asha")));

        Map<String, Object> result = analyticsService.getSalesSummary("weekly");

        assertEquals(new BigDecimal("25.00"), result.get("totalRevenue"));
        assertEquals(2L, result.get("orderCount"));
        assertEquals(new BigDecimal("12.50"), result.get("averageOrderValue"));
        assertEquals("weekly", result.get("period"));
        assertTrue((LocalDateTime) result.get("startDate") != null);
        assertTrue((LocalDateTime) result.get("endDate") != null);
    }

    @Test
    void salesSummaryReturnsZeroAverageWhenThereAreNoCompletedOrders() {
        when(orderRepository.findByDateRange(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.of(order(Order.OrderStatus.CREATED, "20.00", 1L, "Asha")));

        Map<String, Object> result = analyticsService.getSalesSummary("daily");

        assertEquals(BigDecimal.ZERO, result.get("totalRevenue"));
        assertEquals(0L, result.get("orderCount"));
        assertEquals(BigDecimal.ZERO, result.get("averageOrderValue"));
    }

    @Test
    void unknownSalesRangeFallsBackToOneDay() {
        ArgumentCaptor<LocalDateTime> startCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> endCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        when(orderRepository.findByDateRange(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.of());

        analyticsService.getSalesSummary("custom");

        verify(orderRepository).findByDateRange(startCaptor.capture(), endCaptor.capture());
        assertEquals(1, Duration.between(startCaptor.getValue(), endCaptor.getValue()).toDays());
        assertTrue(startCaptor.getValue().isBefore(endCaptor.getValue()));
    }

    @Test
    void topSellingItemsMapsResultsAndLimitsOutputToTen() {
        List<Object[]> rows = IntStream.rangeClosed(1, 12)
                .mapToObj(i -> new Object[]{"Drink " + i, (long) i})
                .collect(Collectors.toList());
        when(orderItemRepository.findTopSellingItems(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(rows);

        List<Map<String, Object>> result = analyticsService.getTopSellingItems("monthly");

        assertEquals(10, result.size());
        assertEquals("Drink 1", result.get(0).get("itemName"));
        assertEquals(1L, result.get(0).get("totalQuantity"));
        assertEquals("Drink 10", result.get(9).get("itemName"));
    }

    @Test
    void inventoryUsageMapsRepositorySummaryAndExcludesCancelledOrders() {
        when(inventoryUsageRepository.findUsageSummary(
                any(LocalDateTime.class), any(LocalDateTime.class), eq(Order.OrderStatus.CANCELLED)))
                .thenReturn(List.of(new Object[]{"Coffee Beans", new BigDecimal("2.50")}));

        List<Map<String, Object>> result = analyticsService.getInventoryUsage("daily");

        assertEquals(1, result.size());
        assertEquals("Coffee Beans", result.get(0).get("itemName"));
        assertEquals(new BigDecimal("2.50"), result.get(0).get("totalUsed"));
        verify(inventoryUsageRepository).findUsageSummary(
                any(LocalDateTime.class), any(LocalDateTime.class), eq(Order.OrderStatus.CANCELLED));
    }

    @Test
    void staffPerformanceAggregatesCompletedOrdersPerCashier() {
        when(orderRepository.findByDateRange(any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.of(
                        order(Order.OrderStatus.COMPLETED, "12.00", 1L, "Asha"),
                        order(Order.OrderStatus.COMPLETED, "8.00", 1L, "Asha"),
                        order(Order.OrderStatus.CREATED, "40.00", 1L, "Asha"),
                        order(Order.OrderStatus.COMPLETED, "7.00", 2L, "Ravi")));

        List<Map<String, Object>> result = analyticsService.getStaffPerformance("daily");
        Map<Long, Map<String, Object>> byUser = result.stream().collect(
                Collectors.toMap(row -> (Long) row.get("userId"), Function.identity()));

        assertEquals(2, byUser.size());
        assertEquals("Asha", byUser.get(1L).get("userName"));
        assertEquals(2L, byUser.get(1L).get("orderCount"));
        assertEquals(new BigDecimal("20.00"), byUser.get(1L).get("totalRevenue"));
        assertEquals(1L, byUser.get(2L).get("orderCount"));
        assertEquals(new BigDecimal("7.00"), byUser.get(2L).get("totalRevenue"));
    }

    private Order order(Order.OrderStatus status, String total, Long cashierId, String cashierName) {
        User cashier = new User();
        cashier.setId(cashierId);
        cashier.setName(cashierName);

        Order order = new Order();
        order.setStatus(status);
        order.setTotal(new BigDecimal(total));
        order.setCashier(cashier);
        return order;
    }
}
