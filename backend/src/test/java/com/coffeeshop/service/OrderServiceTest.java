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
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderDTO result = orderService.updateOrderStatus(42L, "IN_PREPARATION");

        assertEquals("IN_PREPARATION", result.getStatus());
        verify(orderRepository).save(order);
    }

    @Test
    void completingOrderSetsCompletionTimestamp() {
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderDTO result = orderService.updateOrderStatus(42L, "COMPLETED");

        assertEquals("COMPLETED", result.getStatus());
        assertNotNull(order.getCompletedAt());
        assertNotNull(result.getCompletedAt());
        verify(orderRepository).save(order);
    }

    @Test
    void updateOrderStatusThrowsWhenOrderDoesNotExist() {
        when(orderRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> orderService.updateOrderStatus(404L, "READY"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void updateOrderStatusRejectsUnknownStatus() {
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalArgumentException.class,
                () -> orderService.updateOrderStatus(42L, "IN_TRANSIT"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderPersistsCancellationReasonAndStatus() {
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderDTO result = orderService.cancelOrder(42L, "Customer requested cancellation");

        assertEquals("CANCELLED", result.getStatus());
        assertEquals("Customer requested cancellation", result.getCancellationReason());
        verify(orderRepository).save(order);
    }

    @Test
    void cancelOrderRejectsAlreadyCancelledOrder() {
        order.setStatus(Order.OrderStatus.CANCELLED);
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalStateException.class,
                () -> orderService.cancelOrder(42L, "Duplicate request"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderRejectsReadyOrder() {
        order.setStatus(Order.OrderStatus.READY);
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalStateException.class,
                () -> orderService.cancelOrder(42L, "Too late"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderRejectsCompletedOrder() {
        order.setStatus(Order.OrderStatus.COMPLETED);
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));

        assertThrows(IllegalStateException.class,
                () -> orderService.cancelOrder(42L, "Too late"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancelOrderThrowsWhenOrderDoesNotExist() {
        when(orderRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> orderService.cancelOrder(404L, "Unknown order"));

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void getAllOrdersMapsRepositoryResults() {
        when(orderRepository.findAll()).thenReturn(java.util.List.of(order));

        var result = orderService.getAllOrders();

        assertEquals(1, result.size());
        assertEquals(42L, result.get(0).getId());
        assertEquals("Test Cashier", result.get(0).getCashierName());
        verify(orderRepository).findAll();
    }

    @Test
    void getOrdersByStatusFiltersUsingEnumValue() {
        when(orderRepository.findByStatus(Order.OrderStatus.CREATED))
                .thenReturn(java.util.List.of(order));

        var result = orderService.getOrdersByStatus("CREATED");

        assertEquals(1, result.size());
        assertEquals("CREATED", result.get(0).getStatus());
        verify(orderRepository).findByStatus(Order.OrderStatus.CREATED);
    }

    @Test
    void getOrdersByStatusRejectsUnknownStatus() {
        assertThrows(IllegalArgumentException.class,
                () -> orderService.getOrdersByStatus("IN_TRANSIT"));
        verifyNoInteractions(orderRepository);
    }

    @Test
    void getOrderByIdReturnsMappedOrder() {
        when(orderRepository.findById(42L)).thenReturn(Optional.of(order));

        OrderDTO result = orderService.getOrderById(42L);

        assertEquals(42L, result.getId());
        assertEquals(new BigDecimal("105.00"), result.getTotal());
    }

    @Test
    void getOrderByIdThrowsWhenMissing() {
        when(orderRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> orderService.getOrderById(404L));
    }

    @Test
    void resetRevenueCancelsCompletedOrdersAndReturnsCount() {
        Order completed = new Order();
        completed.setStatus(Order.OrderStatus.COMPLETED);
        Order alreadyCancelled = new Order();
        alreadyCancelled.setStatus(Order.OrderStatus.CANCELLED);
        when(orderRepository.findByStatus(Order.OrderStatus.COMPLETED))
                .thenReturn(java.util.List.of(completed, alreadyCancelled));

        int count = orderService.resetRevenue();

        assertEquals(1, count);
        assertEquals(Order.OrderStatus.CANCELLED, completed.getStatus());
        assertEquals("Revenue reset", completed.getCancellationReason());
        verify(orderRepository).save(completed);
        verify(orderRepository, times(1)).save(any(Order.class));
    }

    @Test
    void deleteAllOrdersClearsUsageBeforeOrders() {
        orderService.deleteAllOrders();

        var inOrder = inOrder(inventoryUsageRepository, orderRepository);
        inOrder.verify(inventoryUsageRepository).deleteAll();
        inOrder.verify(orderRepository).deleteAll();
    }
}
