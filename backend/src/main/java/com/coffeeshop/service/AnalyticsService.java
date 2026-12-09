package com.coffeeshop.service;

import com.coffeeshop.entity.Order;
import com.coffeeshop.repository.InventoryUsageRepository;
import com.coffeeshop.repository.OrderItemRepository;
import com.coffeeshop.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@SuppressWarnings("null")
public class AnalyticsService {
    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private InventoryUsageRepository inventoryUsageRepository;

    public Map<String, Object> getSalesSummary(String range) {
        LocalDateTime[] dateRange = getDateRange(range);
        Object[] totals = orderRepository.findSalesSummary(
                dateRange[0], dateRange[1], Order.OrderStatus.COMPLETED);
        BigDecimal totalRevenue = totals[0] == null ? BigDecimal.ZERO : (BigDecimal) totals[0];
        long orderCount = ((Number) totals[1]).longValue();

        Map<String, Object> summary = new HashMap<>();
        summary.put("totalRevenue", totalRevenue);
        summary.put("orderCount", orderCount);
        summary.put("averageOrderValue", orderCount > 0 ? totalRevenue.divide(new BigDecimal(orderCount), 2, RoundingMode.HALF_UP) : BigDecimal.ZERO);
        summary.put("period", range);
        summary.put("startDate", dateRange[0]);
        summary.put("endDate", dateRange[1]);

        return summary;
    }

    public List<Map<String, Object>> getTopSellingItems(String range) {
        LocalDateTime[] dateRange = getDateRange(range);
        List<Object[]> results = orderItemRepository.findTopSellingItems(
                dateRange[0], dateRange[1], PageRequest.of(0, 10));

        return results.stream()
                .map(result -> {
                    Map<String, Object> item = new HashMap<>();
                    item.put("itemName", result[0]);
                    item.put("totalQuantity", result[1]);
                    return item;
                })
                .collect(Collectors.toList());
    }

    public List<Map<String, Object>> getInventoryUsage(String range) {
        LocalDateTime[] dateRange = getDateRange(range);
        List<Object[]> results = inventoryUsageRepository.findUsageSummary(dateRange[0], dateRange[1], Order.OrderStatus.CANCELLED);

        return results.stream()
                .map(result -> {
                    Map<String, Object> usage = new HashMap<>();
                    usage.put("itemName", result[0]);
                    usage.put("totalUsed", result[1]);
                    return usage;
                })
                .collect(Collectors.toList());
    }

    public List<Map<String, Object>> getStaffPerformance(String range) {
        LocalDateTime[] dateRange = getDateRange(range);
        return orderRepository.findStaffPerformanceByDateRange(
                        dateRange[0], dateRange[1], Order.OrderStatus.COMPLETED).stream()
                .map(result -> {
                    Map<String, Object> stats = new HashMap<>();
                    stats.put("userId", result[0]);
                    stats.put("userName", result[1]);
                    stats.put("orderCount", ((Number) result[2]).longValue());
                    stats.put("totalRevenue", result[3] == null ? BigDecimal.ZERO : result[3]);
                    return stats;
                })
                .collect(Collectors.toList());
    }

    private LocalDateTime[] getDateRange(String range) {
        LocalDateTime end = LocalDateTime.now();
        LocalDateTime start;

        switch (range.toLowerCase()) {
            case "daily":
                start = end.minusDays(1);
                break;
            case "weekly":
                start = end.minusWeeks(1);
                break;
            case "monthly":
                start = end.minusMonths(1);
                break;
            default:
                start = end.minusDays(1);
        }

        return new LocalDateTime[]{start, end};
    }
}
