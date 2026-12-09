package com.coffeeshop.service;

import com.coffeeshop.dto.OrderDTO;
import com.coffeeshop.entity.*;
import com.coffeeshop.security.UserDetailsImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.AfterEach;
import java.util.List;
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

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private OrderDTO checkoutWithSharedIngredient() {
        User cashier = order.getCashier();
        UserDetailsImpl principal = new UserDetailsImpl(cashier.getId(), "Cashier",
                "cashier@example.com", "encoded", true, List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        when(userRepository.findById(cashier.getId())).thenReturn(Optional.of(cashier));

        InventoryItem stock = new InventoryItem();
        stock.setId(7L);
        stock.setName("Milk");
        stock.setCurrentStock(new BigDecimal("1.00"));
        MenuItem menu = new MenuItem();
        menu.setId(2L);
        menu.setName("Latte");
        menu.setPrice(new BigDecimal("10.20"));
        MenuIngredient ingredient = new MenuIngredient();
        ingredient.setInventoryItem(stock);
        ingredient.setQuantityRequired(new BigDecimal("0.60"));
        menu.setIngredients(List.of(ingredient));
        when(menuItemRepository.findById(2L)).thenReturn(Optional.of(menu));

        OrderDTO request = new OrderDTO();
        OrderDTO.OrderItemDTO first = new OrderDTO.OrderItemDTO();
        first.setMenuItemId(2L);
        first.setQuantity(1);
        OrderDTO.OrderItemDTO second = new OrderDTO.OrderItemDTO();
        second.setMenuItemId(2L);
        second.setQuantity(1);
        request.setItems(List.of(first, second));
        return request;
    }

    @Test
    void rejectsCombinedIngredientDemandWhenDatabaseCannotDeductStock() {
        OrderDTO request = checkoutWithSharedIngredient();
        MenuItem menu = menuItemRepository.findById(2L).orElseThrow();
        when(menuItemRepository.findByIdWithIngredients(2L)).thenReturn(menu);
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(inventoryItemRepository.deductStock(eq(7L), eq(new BigDecimal("1.20")), any())).thenReturn(0);

        assertThrows(IllegalStateException.class, () -> orderService.createOrder(request));
        verify(inventoryItemRepository).deductStock(eq(7L), eq(new BigDecimal("1.20")), any());
        verifyNoInteractions(inventoryUsageRepository);
    }

    @Test
    void checkoutUsesServerCalculatedRoundingAndAggregatedStock() {
        OrderDTO request = checkoutWithSharedIngredient();
        request.setRoundOff(new BigDecimal("-999.00"));
        MenuItem menu = menuItemRepository.findById(2L).orElseThrow();
        when(menuItemRepository.findByIdWithIngredients(2L)).thenReturn(menu);
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(inventoryItemRepository.deductStock(eq(7L), eq(new BigDecimal("1.20")), any())).thenReturn(1);

        OrderDTO result = orderService.createOrder(request);
        assertEquals(new BigDecimal("21.00"), result.getTotal());
        assertEquals(new BigDecimal("-0.42"), result.getRoundOff());
        verify(inventoryItemRepository).deductStock(eq(7L), eq(new BigDecimal("1.20")), any());
        verify(inventoryUsageRepository).save(any(InventoryUsage.class));
    }

    @Test
    void rejectsDiscountGreaterThanSubtotal() {
        OrderDTO request = checkoutWithSharedIngredient();
        request.setDiscount(new BigDecimal("100.00"));
        assertThrows(IllegalArgumentException.class, () -> orderService.createOrder(request));
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void cancellationRestoresRecordedUsageRatherThanCurrentRecipe() {
        when(orderRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        InventoryItem stock = new InventoryItem();
        stock.setId(7L);
        InventoryUsage usage = new InventoryUsage();
        usage.setInventoryItem(stock);
        usage.setQuantityUsed(new BigDecimal("1.20"));
        when(inventoryUsageRepository.findByOrderId(42L)).thenReturn(List.of(usage));
        when(inventoryItemRepository.restoreStock(eq(7L), eq(new BigDecimal("1.20")), any())).thenReturn(1);

        orderService.cancelOrder(42L, "Customer request");
        verify(inventoryItemRepository).restoreStock(eq(7L), eq(new BigDecimal("1.20")), any());
        verifyNoInteractions(menuItemRepository);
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
