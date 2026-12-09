package com.coffeeshop.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class MenuItemDTO {
    private Long id;
    
    @NotBlank(message = "Name is required")
    @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
    private String name;
    
    @NotNull(message = "Category is required")
    private Long categoryId;
    
    private String categoryName;
    
    @NotNull(message = "Price is required")
    @Positive(message = "Price must be positive")
    private BigDecimal price;
    
    @Size(max = 1000, message = "Description must not exceed 1000 characters")
    private String description;
    
    @Size(max = 500, message = "Image URL must not exceed 500 characters")
    private String imageUrl;
    
    private Boolean active;
    @Valid
    private List<@NotNull IngredientDTO> ingredients;
    
    @Data
    public static class IngredientDTO {
        @Positive(message = "Inventory item ID must be positive")
        private Long inventoryItemId;
        @Size(max = 100)
        private String inventoryItemName;
        @NotNull(message = "Ingredient quantity is required")
        @Positive(message = "Ingredient quantity must be positive")
        @jakarta.validation.constraints.Digits(integer = 8, fraction = 2)
        private BigDecimal quantityRequired;
        @Size(max = 20)
        private String unit;
    }
}
