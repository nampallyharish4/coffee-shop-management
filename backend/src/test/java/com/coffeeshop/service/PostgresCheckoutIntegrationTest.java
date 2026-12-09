package com.coffeeshop.service;

import com.coffeeshop.dto.OrderDTO;
import com.coffeeshop.entity.*;
import com.coffeeshop.repository.*;
import com.coffeeshop.security.UserDetailsImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "RUN_POSTGRES_INTEGRATION_TESTS", matches = "true")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/coffee_shop_test",
        "spring.datasource.username=coffee_test",
        "spring.datasource.password=ci-only-password",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.data-seed.enabled=false",
        "app.migration.mysql-to-supabase.enabled=false",
        "jwt.secret=integration-test-only-signing-key-32-characters",
        "spring.datasource.hikari.connection-timeout=10000"
})
class PostgresCheckoutIntegrationTest {
    @Autowired private UserRepository users;
    @Autowired private CategoryRepository categories;
    @Autowired private InventoryItemRepository inventory;
    @Autowired private MenuItemRepository menus;
    @Autowired private OrderService orders;
    @Autowired private JdbcTemplate jdbc;

    private record Fixture(User cashier, User secondCashier, Long menu, Long stock) {}

    private User cashier() {
        User user = new User();
        user.setName("Test Cashier");
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setPassword("not-used-by-integration-test");
        return users.saveAndFlush(user);
    }

    private InventoryItem stock(String quantity) {
        InventoryItem item = new InventoryItem();
        item.setName("Stock-" + UUID.randomUUID());
        item.setUnit("kg");
        item.setCurrentStock(new BigDecimal(quantity));
        item.setReorderLevel(BigDecimal.ZERO);
        return inventory.saveAndFlush(item);
    }

    private MenuIngredient ingredient(MenuItem menu, InventoryItem stock, String quantity) {
        MenuIngredient ingredient = new MenuIngredient();
        ingredient.setMenuItem(menu);
        ingredient.setInventoryItem(stock);
        ingredient.setQuantityRequired(new BigDecimal(quantity));
        return ingredient;
    }

    private Fixture fixture(boolean secondInsufficientIngredient) {
        User first = cashier();
        User second = cashier();
        InventoryItem stock = stock("1.00");
        Category category = categories.saveAndFlush(new Category(null, "Category-" + UUID.randomUUID(), "Test"));
        MenuItem menu = new MenuItem();
        menu.setName("Test Latte");
        menu.setCategory(category);
        menu.setPrice(new BigDecimal("10.00"));
        menu.getIngredients().add(ingredient(menu, stock, "0.60"));
        if (secondInsufficientIngredient) {
            menu.getIngredients().add(ingredient(menu, stock("0.10"), "0.60"));
        }
        menu = menus.saveAndFlush(menu);
        return new Fixture(first, second, menu.getId(), stock.getId());
    }

    private OrderDTO request(Long menu, String key) {
        OrderDTO dto = new OrderDTO();
        dto.setRequestId(key);
        OrderDTO.OrderItemDTO item = new OrderDTO.OrderItemDTO();
        item.setMenuItemId(menu);
        item.setQuantity(1);
        dto.setItems(List.of(item));
        return dto;
    }

    private <T> T asCashier(User user, Callable<T> task) throws Exception {
        UserDetailsImpl principal = new UserDetailsImpl(user.getId(), user.getName(),
                user.getEmail(), user.getPassword(), true, List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        try {
            return task.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private long countOrders(User user) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE cashier_id = ?", Long.class, user.getId());
    }

    private long countUsage(Long stockId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM inventory_usage WHERE inventory_item_id = ?", Long.class, stockId);
    }

    private void assertStock(Long id, String expected) {
        BigDecimal actual = inventory.findById(id).orElseThrow().getCurrentStock();
        assertEquals(0, actual.compareTo(new BigDecimal(expected)));
    }

    @Test
    void simultaneousIdenticalCheckoutCreatesOneOrderAndOneDeduction() throws Exception {
        Fixture f = fixture(false);
        String key = UUID.randomUUID().toString();
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Long> checkout = () -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return asCashier(f.cashier(), () -> orders.createOrder(request(f.menu(), key)).getId());
            };
            var first = pool.submit(checkout);
            var second = pool.submit(checkout);
            start.countDown();
            assertEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        }
        assertEquals(1, countOrders(f.cashier()));
        assertEquals(1, countUsage(f.stock()));
        assertStock(f.stock(), "0.40");
    }

    @Test
    void simultaneousDistinctCashiersCannotOversell() throws Exception {
        Fixture f = fixture(false);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> attempt(f, f.cashier(), start));
            var second = pool.submit(() -> attempt(f, f.secondCashier(), start));
            start.countDown();
            assertNotEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        }
        assertEquals(1, countOrders(f.cashier()) + countOrders(f.secondCashier()));
        assertEquals(1, countUsage(f.stock()));
        assertStock(f.stock(), "0.40");
    }

    private boolean attempt(Fixture f, User cashier, CountDownLatch start) throws Exception {
        assertTrue(start.await(10, TimeUnit.SECONDS));
        try {
            asCashier(cashier, () -> orders.createOrder(request(f.menu(), UUID.randomUUID().toString())));
            return true;
        } catch (IllegalStateException ex) {
            assertTrue(ex.getMessage().contains("Insufficient stock"), ex.getMessage());
            return false;
        }
    }

    @Test
    void laterIngredientFailureRollsBackEarlierDeductionAndOrder() throws Exception {
        Fixture f = fixture(true);
        assertThrows(IllegalStateException.class, () ->
                asCashier(f.cashier(), () -> orders.createOrder(request(f.menu(), UUID.randomUUID().toString()))));
        assertEquals(0, countOrders(f.cashier()));
        assertEquals(0, countUsage(f.stock()));
        assertStock(f.stock(), "1.00");
    }

    @Test
    void cancellationRestoresStockExactlyOnce() throws Exception {
        Fixture f = fixture(false);
        Long orderId = asCashier(f.cashier(),
                () -> orders.createOrder(request(f.menu(), UUID.randomUUID().toString())).getId());
        assertStock(f.stock(), "0.40");
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> cancel = () -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                try {
                    orders.cancelOrder(orderId, "Test cancellation");
                    return true;
                } catch (IllegalStateException ex) {
                    assertTrue(ex.getMessage().contains("already cancelled"), ex.getMessage());
                    return false;
                }
            };
            var first = pool.submit(cancel);
            var second = pool.submit(cancel);
            start.countDown();
            assertNotEquals(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        }
        assertStock(f.stock(), "1.00");
        assertEquals("CANCELLED", orders.getOrderById(orderId).getStatus());
    }
}
