package com.coffeeshop.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.Valid;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class OrderDTO {
    private Long id;
    @jakarta.validation.constraints.Pattern(regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}", message = "Invalid checkout request ID")
    private String requestId;
    private Long cashierId;
    private String cashierName;
    private String status;
    private BigDecimal subtotal;
    @PositiveOrZero(message = "Discount cannot be negative")
    private BigDecimal discount;
    private BigDecimal tax;
    private BigDecimal total;
    private BigDecimal roundOff;
    private String couponCode;
    private String cancellationReason;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
    
    @NotEmpty(message = "Order must have at least one item")
    @Valid
    private List<@NotNull OrderItemDTO> items;
    
    @Valid
    private PaymentDTO payment;
    
    @Data
    public static class OrderItemDTO {
        @NotNull(message = "Menu item ID is required")
        private Long menuItemId;
        
        private String menuItemName;
        private BigDecimal price;
        
        @NotNull(message = "Quantity is required")
        @Positive(message = "Quantity must be positive")
        private Integer quantity;
        
        private BigDecimal subtotal;
    }
    
    @Data
    public static class PaymentDTO {
        @NotNull(message = "Payment method is required")
        private String method;
        
        @NotNull(message = "Amount is required")
        private BigDecimal amount;
        
        private String transactionId;
    }
}
