package com.coffeeshop.security;

import com.coffeeshop.config.SecurityConfig;
import com.coffeeshop.controller.OrderController;
import com.coffeeshop.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(OrderController.class)
@Import({SecurityConfig.class, AuthEntryPointJwt.class, RestAccessDeniedHandler.class})
class SecurityAuthorizationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtUtils jwtUtils;

    @MockBean
    private UserDetailsServiceImpl userDetailsService;

    @MockBean
    private OrderService orderService;

    // The application enables JPA auditing globally; provide its mapping-context dependency in this MVC slice.
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    void unauthenticatedRequestToProtectedEndpointReturnsJson401() throws Exception {
        mockMvc.perform(get("/api/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Unauthorized:")));

        verifyNoInteractions(orderService);
    }

    @Test
    void malformedBearerTokenDoesNotAuthenticateRequest() throws Exception {
        when(jwtUtils.validateJwtToken("not-a-valid-token")).thenReturn(false);

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer not-a-valid-token"))
                .andExpect(status().isUnauthorized());

        verify(userDetailsService, never()).loadUserByUsername(anyString());
        verifyNoInteractions(orderService);
    }

    @Test
    void cashierCanReadOrders() throws Exception {
        authenticateAs("cashier@example.com", "ROLE_CASHIER");
        when(orderService.getAllOrders()).thenReturn(List.of());

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer valid-cashier-token"))
                .andExpect(status().isOk());

        verify(orderService).getAllOrders();
    }

    @Test
    void baristaCanReadOrders() throws Exception {
        authenticateAs("barista@example.com", "ROLE_BARISTA");
        when(orderService.getAllOrders()).thenReturn(List.of());

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer valid-barista-token"))
                .andExpect(status().isOk());

        verify(orderService).getAllOrders();
    }

    @Test
    void inventoryManagerCannotReadOrders() throws Exception {
        authenticateAs("inventory@example.com", "ROLE_INVENTORY_MANAGER");

        mockMvc.perform(get("/api/orders")
                        .header("Authorization", "Bearer valid-inventory-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        verifyNoInteractions(orderService);
    }

    @Test
    void revenueResetIsDisabledEvenForAdminByDefault() throws Exception {
        authenticateAs("cashier@example.com", "ROLE_CASHIER");

        mockMvc.perform(post("/api/orders/reset-revenue")
                        .header("Authorization", "Bearer valid-cashier-token"))
                .andExpect(status().isForbidden());

        verify(orderService, never()).resetRevenue();

        authenticateAs("admin@example.com", "ROLE_ADMIN");

        mockMvc.perform(post("/api/orders/reset-revenue")
                        .header("Authorization", "Bearer valid-admin-token"))
                .andExpect(status().isForbidden());

        verify(orderService, never()).resetRevenue();
    }

    @Test
    void adminCannotDeleteAllOrdersByDefault() throws Exception {
        authenticateAs("admin@example.com", "ROLE_ADMIN");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/orders")
                        .header("Authorization", "Bearer valid-admin-token"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(orderService);
    }

    @Test
    void disabledAccountCannotReuseValidToken() throws Exception {
        authenticateAs("cashier@example.com", "ROLE_CASHIER");
        when(userDetailsService.loadUserByUsername("cashier@example.com"))
                .thenReturn(new UserDetailsImpl(7L, "Disabled", "cashier@example.com",
                        "encoded-password", false, List.of(new SimpleGrantedAuthority("ROLE_CASHIER"))));

        mockMvc.perform(get("/api/orders").header("Authorization", "Bearer valid-cashier-token"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(orderService);
    }

    @Test
    void baristaCannotCreateOrders() throws Exception {
        authenticateAs("barista@example.com", "ROLE_BARISTA");
        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer valid-barista-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[{\"menuItemId\":1,\"quantity\":1}]}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(orderService);
    }

    @Test
    void cashierCannotSubmitNegativeQuantity() throws Exception {
        authenticateAs("cashier@example.com", "ROLE_CASHIER");
        mockMvc.perform(post("/api/orders").header("Authorization", "Bearer valid-cashier-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[{\"menuItemId\":1,\"quantity\":-1}]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(orderService);
    }

    private void authenticateAs(String email, String role) {
        String tokenRole = role.substring("ROLE_".length()).toLowerCase().replace("inventory_manager", "inventory");
        String token = "valid-" + tokenRole + "-token";
        UserDetailsImpl principal = new UserDetailsImpl(
                7L,
                "Test User",
                email,
                "encoded-password",
                true,
                List.of(new SimpleGrantedAuthority(role))
        );
        when(jwtUtils.validateJwtToken(token)).thenReturn(true);
        when(jwtUtils.getUserNameFromJwtToken(token)).thenReturn(email);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(principal);
    }
}
