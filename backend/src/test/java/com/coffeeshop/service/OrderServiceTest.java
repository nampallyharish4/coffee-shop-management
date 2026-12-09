package com.coffeeshop.service;

import com.coffeeshop.dto.OrderDTO;
import com.coffeeshop.entity.InventoryItem;
import com.coffeeshop.entity.InventoryUsage;
import com.coffeeshop.entity.MenuIngredient;
import com.coffeeshop.entity.MenuItem;
import com.coffeeshop.entity.Order;
import com.coffeeshop.entity.OrderItem;
import com.coffeeshop.entity.Payment;
import com.coffeeshop.entity.User;
import com.coffeeshop.repository.InventoryItemRepository;
import com.coffeeshop.repository.InventoryUsageRepository;
import com.coffeeshop.repository.MenuItemRepository;
import com.coffeeshop.repository.OrderRepository;
import com.coffeeshop.repository.UserRepository;
import com.coffeeshop.security.UserDetailsImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

    private User cashier;
    private MenuItem menuItem;
    private InventoryItem inventoryItem;

    @BeforeEach
    void setUp() {
        cashier = new User();
        cashier.setId(3L);
        cashier.setName("Test Cashier");

        UserDetailsImpl principal = new UserDetailsImpl(
                cashier.getId(), cashier.getName(), "cashier@example.test",
                "not-used", true, List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        inventoryItem = new InventoryItem();
        inventoryItem.setId(11L);
        inventoryItem.setName("Espresso beans");
        inventoryItem.setCurrentStock(new BigDecimal("10.00"));
        inventoryItem.setReorderLevel(new BigDecimal("2.00"));
        inventoryItem.setUnitPrice(new BigDecimal("2.50"));

        MenuIngredient ingredient = new MenuIngredient();
        ingredient.setInventoryItem(inventoryItem);
        ingredient.setQuantityRequired(new BigDecimal("0.25"));

        menuItem = new MenuItem();
        menuItem.setId(7L);
        menuItem.setName("Espresso");
        menuItem.setPrice(new BigDecimal("4.00"));
        menuItem.setIngredients(List.of(ingredient));
        ingredient.setMenuItem(menuItem);

    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createOrderCalculatesTotalsAndDeductsInventory() {
        stubCreateOrderLookups();
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            order.setId(22L);
            return order;
        });

        OrderDTO result = orderService.createOrder(orderRequest(2));

        assertEquals(22L, result.getId());
        assertEquals(3L, result.getCashierId());
        assertEquals("Test Cashier", result.getCashierName());
        assertEquals("CREATED", result.getStatus());
        assertAmount("8.00", result.getSubtotal());
        assertAmount("0.40", result.getTax());
        assertAmount("8.00", result.getTotal());
        assertAmount("-0.40", result.getRoundOff());
        assertEquals(1, result.getItems().size());
        assertEquals("Espresso", result.getItems().get(0).getMenuItemName());
        assertAmount("9.50", inventoryItem.getCurrentStock());

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        Order savedOrder = orderCaptor.getValue();
        assertSame(cashier, savedOrder.getCashier());
        assertEquals(1, savedOrder.getItems().size());
        assertAmount("8.00", savedOrder.getItems().get(0).getSubtotal());
        assertEquals("CASH", result.getPayment().getMethod());
        assertAmount("8.00", result.getPayment().getAmount());

        ArgumentCaptor<com.coffeeshop.entity.InventoryUsage> usageCaptor =
                ArgumentCaptor.forClass(com.coffeeshop.entity.InventoryUsage.class);
        verify(inventoryUsageRepository).save(usageCaptor.capture());
        assertAmount("0.50", usageCaptor.getValue().getQuantityUsed());
        assertAmount("1.2500", usageCaptor.getValue().getTotalCost());
        verify(inventoryItemRepository).save(same(inventoryItem));
    }

    @Test
    void createOrderRejectsInsufficientStockBeforePersisting() {
        stubCreateOrderLookups();
        inventoryItem.setCurrentStock(new BigDecimal("0.49"));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> orderService.createOrder(orderRequest(2)));

        assertEquals("Insufficient stock for ingredient: Espresso beans", exception.getMessage());
        verify(orderRepository, never()).save(any(Order.class));
        verify(inventoryItemRepository, never()).save(any(InventoryItem.class));
        verify(inventoryUsageRepository, never()).save(any(InventoryUsage.class));
    }

    @Test
    void cancelOrderRejectsCompletedOrders() {
        Order completedOrder = new Order();
        completedOrder.setStatus(Order.OrderStatus.COMPLETED);
        when(orderRepository.findById(22L)).thenReturn(Optional.of(completedOrder));

        assertThrows(IllegalStateException.class, () -> orderService.cancelOrder(22L, "Requested"));

        verify(orderRepository, never()).save(any(Order.class));
        verify(inventoryItemRepository, never()).save(any(InventoryItem.class));
    }

    @Test
    void getAllOrdersUsesDetailsFetchAndMapsOrderRelations() {
        Order order = new Order();
        order.setId(22L);
        order.setCashier(cashier);
        order.setStatus(Order.OrderStatus.CREATED);
        order.setItems(List.of(orderItem(order)));

        Payment payment = new Payment();
        payment.setMethod(Payment.PaymentMethod.CASH);
        payment.setAmount(new BigDecimal("4.00"));
        order.setPayment(payment);

        when(orderRepository.findAllWithDetails()).thenReturn(List.of(order));

        List<OrderDTO> results = orderService.getAllOrders();

        assertEquals(1, results.size());
        assertEquals("Test Cashier", results.get(0).getCashierName());
        assertEquals("Espresso", results.get(0).getItems().get(0).getMenuItemName());
        assertEquals("CASH", results.get(0).getPayment().getMethod());
        verify(orderRepository).findAllWithDetails();
        verify(orderRepository, never()).findAll();
    }

    private OrderDTO orderRequest(int quantity) {
        OrderDTO.OrderItemDTO item = new OrderDTO.OrderItemDTO();
        item.setMenuItemId(menuItem.getId());
        item.setQuantity(quantity);

        OrderDTO.PaymentDTO payment = new OrderDTO.PaymentDTO();
        payment.setMethod("CASH");
        payment.setAmount(new BigDecimal("8.00"));

        OrderDTO request = new OrderDTO();
        request.setItems(List.of(item));
        request.setPayment(payment);
        return request;
    }

    private void stubCreateOrderLookups() {
        when(userRepository.findById(cashier.getId())).thenReturn(Optional.of(cashier));
        when(menuItemRepository.findById(menuItem.getId())).thenReturn(Optional.of(menuItem));
        when(menuItemRepository.findByIdWithIngredients(menuItem.getId())).thenReturn(menuItem);
    }

    private OrderItem orderItem(Order order) {
        OrderItem item = new OrderItem();
        item.setOrder(order);
        item.setMenuItem(menuItem);
        item.setQuantity(1);
        item.setPrice(menuItem.getPrice());
        item.setSubtotal(menuItem.getPrice());
        return item;
    }

    private void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }
}
