package com.coffeeshop.service;

import com.coffeeshop.dto.OrderDTO;
import com.coffeeshop.entity.Order;
import com.coffeeshop.entity.User;
import com.coffeeshop.exception.ResourceNotFoundException;
import com.coffeeshop.repository.*;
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
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private MenuItemRepository menuItemRepository;

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private InventoryUsageRepository inventoryUsageRepository;

    @InjectMocks
    private OrderService orderService;

    private Order order;

    @BeforeEach
    void setUp() {
        User cashier = new User();
        cashier.setId(12L);
        cashier.setName("Test Cashier");

        order = new Order();
        order.setId(42L);
        order.setCashier(cashier);
        order.setStatus(Order.OrderStatus.CREATED);
        order.setSubtotal(new BigDecimal("100.00"));
        order.setDiscount(BigDecimal.ZERO);
        order.setTax(new BigDecimal("5.00"));
        order.setTotal(new BigDecimal("105.00"));
        order.setRoundOff(BigDecimal.ZERO);
    }

    @Test
    void updateOrderStatusPersistsNewStatus() {
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderDTO result = orderService.updateOrderStatus(42L, "IN_PREPARATION");

        assertEquals("IN_PREPARATION", result.getStatus());
        verify(orderRepository).save(order);
    }

    @Test
    void completingOrderSetsCompletionTimestamp() {
        order.setStatus(Order.OrderStatus.READY);
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderDTO result = orderService.updateOrderStatus(42L, "COMPLETED");

        assertEquals("COMPLETED", result.getStatus());
        assertNotNull(order.getCompletedAt());
        assertNotNull(result.getCompletedAt());
        verify(orderRepository).save(order);
    }

    @Test
    void updateOrderStatusThrowsWhenOrderDoesNotExist() {
        when(orderRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> orderService.updateOrderStatus(404L, "READY"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void updateOrderStatusRejectsUnknownStatus() {
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalArgumentException.class,
                () -> orderService.updateOrderStatus(42L, "IN_TRANSIT"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cannotBypassCancellationWorkflow() {
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));
        assertThrows(IllegalStateException.class,
                () -> orderService.updateOrderStatus(42L, "CANCELLED"));
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cannotReopenCompletedOrder() {
        order.setStatus(Order.OrderStatus.COMPLETED);
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));
        assertThrows(IllegalStateException.class,
                () -> orderService.updateOrderStatus(42L, "CREATED"));
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderPersistsCancellationReasonAndStatus() {
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderDTO result = orderService.cancelOrder(42L, "Customer requested cancellation");

        assertEquals("CANCELLED", result.getStatus());
        assertEquals("Customer requested cancellation", result.getCancellationReason());
        verify(orderRepository).save(order);
    }

    @Test
    void cancelOrderRejectsAlreadyCancelledOrder() {
        order.setStatus(Order.OrderStatus.CANCELLED);
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalStateException.class,
                () -> orderService.cancelOrder(42L, "Duplicate request"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderRejectsReadyOrder() {
        order.setStatus(Order.OrderStatus.READY);
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalStateException.class,
                () -> orderService.cancelOrder(42L, "Too late"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderRejectsCompletedOrder() {
        order.setStatus(Order.OrderStatus.COMPLETED);
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalStateException.class,
                () -> orderService.cancelOrder(42L, "Too late"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderThrowsWhenOrderDoesNotExist() {
        when(orderRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> orderService.cancelOrder(404L, "Unknown order"));

        verify(orderRepository, never()).save(any(Order.class));
    }
}
