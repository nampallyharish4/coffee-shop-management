package com.coffeeshop.service;

import com.coffeeshop.dto.OrderDTO;
import com.coffeeshop.entity.*;
import com.coffeeshop.exception.ResourceNotFoundException;
import com.coffeeshop.repository.*;
import com.coffeeshop.security.UserDetailsImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@SuppressWarnings("null")
public class OrderService {
    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MenuItemRepository menuItemRepository;

    @Autowired
    private InventoryItemRepository inventoryItemRepository;

    @Autowired
    private InventoryUsageRepository inventoryUsageRepository;

    private static final BigDecimal TAX_RATE = new BigDecimal("0.05"); // 5% tax

    @Transactional(readOnly = true)
    public List<OrderDTO> getAllOrders() {
        return orderRepository.findAll().stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<OrderDTO> getOrdersByStatus(String status) {
        Order.OrderStatus orderStatus = Order.OrderStatus.valueOf(status);
        return orderRepository.findByStatus(orderStatus).stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public OrderDTO getOrderById(long id) {
        return orderRepository.findById(id)
                .map(this::convertToDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    @Transactional
    public OrderDTO createOrder(OrderDTO dto) {
        UserDetailsImpl userDetails = (UserDetailsImpl) SecurityContextHolder.getContext()
                .getAuthentication().getPrincipal();
        
        Long cashierId = Objects.requireNonNull(userDetails.getId(), "User ID is required");
        String requestId = dto.getRequestId() == null ? null
                : java.util.UUID.fromString(dto.getRequestId()).toString();
        // Serialize requests from the same cashier across application instances.
        if (requestId != null) {
            userRepository.lockCashierForCheckout(cashierId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        }
        User cashier = userRepository.findById(cashierId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (requestId != null) {
            var existing = orderRepository.findByCashierIdAndRequestId(cashierId, requestId);
            if (existing.isPresent()) {
                Order original = existing.get();
                if (!matchesCheckout(original, dto)) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.CONFLICT, "Checkout request ID already used for different order details");
                }
                return convertToDTO(original);
            }
        }

        Order order = new Order();
        order.setRequestId(requestId);
        order.setCashier(cashier);
        order.setStatus(Order.OrderStatus.CREATED);

        BigDecimal subtotal = BigDecimal.ZERO;
        
        for (OrderDTO.OrderItemDTO itemDTO : dto.getItems()) {
            Long menuItemId = Objects.requireNonNull(itemDTO.getMenuItemId(), "Menu item ID is required");
            MenuItem menuItem = menuItemRepository.findById(menuItemId)
                    .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));

            if (!Boolean.TRUE.equals(menuItem.getActive())) {
                throw new IllegalArgumentException("Menu item is inactive");
            }
            if (itemDTO.getQuantity() == null || itemDTO.getQuantity() <= 0) {
                throw new IllegalArgumentException("Quantity must be positive");
            }
            OrderItem orderItem = new OrderItem();
            orderItem.setOrder(order);
            orderItem.setMenuItem(menuItem);
            orderItem.setQuantity(itemDTO.getQuantity());
            orderItem.setPrice(menuItem.getPrice());
            orderItem.setSubtotal(menuItem.getPrice().multiply(new BigDecimal(itemDTO.getQuantity())));
            
            order.getItems().add(orderItem);
            subtotal = subtotal.add(orderItem.getSubtotal());
        }

        order.setSubtotal(subtotal);
        order.setDiscount(dto.getDiscount() != null ? dto.getDiscount() : BigDecimal.ZERO);
        if (order.getDiscount().signum() < 0 || order.getDiscount().compareTo(subtotal) > 0) {
            throw new IllegalArgumentException("Discount must be between zero and subtotal");
        }
        order.setCouponCode(dto.getCouponCode());
        
        BigDecimal taxableAmount = subtotal.subtract(order.getDiscount());
        order.setTax(taxableAmount.multiply(TAX_RATE).setScale(2, RoundingMode.HALF_UP));
        
        BigDecimal rawTotal = taxableAmount.add(order.getTax());
        
        BigDecimal roundedTotal = rawTotal.setScale(0, RoundingMode.HALF_UP).setScale(2);
        order.setRoundOff(roundedTotal.subtract(rawTotal));
        order.setTotal(roundedTotal);

        if (dto.getPayment() != null) {
            Payment payment = new Payment();
            payment.setOrder(order);
            payment.setMethod(Payment.PaymentMethod.valueOf(dto.getPayment().getMethod()));
            payment.setAmount(order.getTotal());
            payment.setTransactionId(dto.getPayment().getTransactionId());
            order.setPayment(payment);
        }

        Order savedOrder = Objects.requireNonNull(orderRepository.save(order));
        deductInventory(savedOrder);
        
        return convertToDTO(savedOrder);
    }

    @Transactional
    public OrderDTO updateOrderStatus(long id, String status) {
        Order order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        Order.OrderStatus newStatus = Order.OrderStatus.valueOf(status);
        Order.OrderStatus current = order.getStatus();
        if (current == newStatus) {
            return convertToDTO(order);
        }
        boolean allowed = switch (current) {
            case CREATED -> newStatus == Order.OrderStatus.IN_PREPARATION;
            case IN_PREPARATION -> newStatus == Order.OrderStatus.READY;
            case READY -> newStatus == Order.OrderStatus.COMPLETED;
            default -> false;
        };
        if (!allowed) {
            throw new IllegalStateException("Invalid order status transition");
        }
        order.setStatus(newStatus);

        if (newStatus == Order.OrderStatus.COMPLETED) {
            order.setCompletedAt(LocalDateTime.now());
        }

        Order updated = Objects.requireNonNull(orderRepository.save(order));
        return convertToDTO(updated);
    }

    @Transactional
    public OrderDTO cancelOrder(long id, String reason) {
        Order order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        if (order.getStatus() == Order.OrderStatus.CANCELLED) {
             throw new IllegalStateException("Order is already cancelled");
        }
        if (order.getStatus() == Order.OrderStatus.COMPLETED) {
             throw new IllegalStateException("Cannot cancel a completed order");
        }
        if (order.getStatus() == Order.OrderStatus.READY) {
             throw new IllegalStateException("Cannot cancel an order that is ready for pickup");
        }

        order.setStatus(Order.OrderStatus.CANCELLED);
        order.setCancellationReason(reason);

        restoreInventory(order);

        Order updated = Objects.requireNonNull(orderRepository.save(order));
        return convertToDTO(updated);
    }

    @Transactional
    public int resetRevenue() {
        List<Order> completedOrders = orderRepository.findByStatus(Order.OrderStatus.COMPLETED);
        int cancelledCount = 0;
        
        for (Order order : completedOrders) {
            if (order.getStatus() != Order.OrderStatus.CANCELLED) {
                order.setStatus(Order.OrderStatus.CANCELLED);
                order.setCancellationReason("Revenue reset");
                orderRepository.save(order);
                cancelledCount++;
            }
        }
        
        return cancelledCount;
    }

    @Transactional
    public void deleteAllOrders() {
        inventoryUsageRepository.deleteAll();
        orderRepository.deleteAll();
    }

    private boolean matchesCheckout(Order order, OrderDTO request) {
        Map<Long, Long> originalItems = new TreeMap<>();
        Map<Long, Long> requestedItems = new TreeMap<>();
        for (OrderItem item : order.getItems()) {
            originalItems.merge(item.getMenuItem().getId(), (long) item.getQuantity(), Long::sum);
        }
        for (OrderDTO.OrderItemDTO item : request.getItems()) {
            requestedItems.merge(item.getMenuItemId(), item.getQuantity().longValue(), Long::sum);
        }
        BigDecimal discount = request.getDiscount() == null ? BigDecimal.ZERO : request.getDiscount();
        if (!originalItems.equals(requestedItems) || order.getDiscount().compareTo(discount) != 0
                || !Objects.equals(order.getCouponCode(), request.getCouponCode())) {
            return false;
        }
        if (order.getPayment() == null || request.getPayment() == null) {
            return order.getPayment() == null && request.getPayment() == null;
        }
        return order.getPayment().getMethod().name().equals(request.getPayment().getMethod())
                && Objects.equals(order.getPayment().getTransactionId(), request.getPayment().getTransactionId());
    }

    private void deductInventory(Order order) {
        Map<Long, BigDecimal> required = new TreeMap<>();
        Map<Long, InventoryItem> items = new TreeMap<>();
        for (OrderItem orderItem : order.getItems()) {
            MenuItem menuItem = menuItemRepository.findByIdWithIngredients(orderItem.getMenuItem().getId());
            for (MenuIngredient ingredient : menuItem.getIngredients()) {
                InventoryItem item = ingredient.getInventoryItem();
                BigDecimal quantity = ingredient.getQuantityRequired()
                        .multiply(BigDecimal.valueOf(orderItem.getQuantity()));
                if (quantity.signum() <= 0) {
                    throw new IllegalStateException("Invalid recipe quantity");
                }
                required.merge(item.getId(), quantity, BigDecimal::add);
                items.put(item.getId(), item);
            }
        }

        // Conditional database updates prevent overselling even under concurrent checkout.
        // Sorted IDs give concurrent transactions a consistent lock acquisition order.
        for (Map.Entry<Long, BigDecimal> entry : required.entrySet()) {
            InventoryItem item = items.get(entry.getKey());
            BigDecimal quantity = entry.getValue();
            if (inventoryItemRepository.deductStock(item.getId(), quantity, LocalDateTime.now()) != 1) {
                throw new IllegalStateException("Insufficient stock for ingredient: " + item.getName());
            }
            InventoryUsage usage = new InventoryUsage();
            usage.setOrder(order);
            usage.setInventoryItem(item);
            usage.setQuantityUsed(quantity);
            BigDecimal unitPrice = item.getUnitPrice() != null ? item.getUnitPrice() : BigDecimal.ZERO;
            usage.setTotalCost(quantity.multiply(unitPrice));
            inventoryUsageRepository.save(usage);
        }
    }

    private void restoreInventory(Order order) {
        // Restore the original recorded quantities, not today's potentially edited recipe.
        Map<Long, BigDecimal> restored = new TreeMap<>();
        for (InventoryUsage usage : inventoryUsageRepository.findByOrderId(order.getId())) {
            restored.merge(usage.getInventoryItem().getId(), usage.getQuantityUsed(), BigDecimal::add);
        }
        for (Map.Entry<Long, BigDecimal> entry : restored.entrySet()) {
            if (inventoryItemRepository.restoreStock(entry.getKey(), entry.getValue(), LocalDateTime.now()) != 1) {
                throw new IllegalStateException("Unable to restore inventory");
            }
        }
    }

    private OrderDTO convertToDTO(Order order) {
        OrderDTO dto = new OrderDTO();
        dto.setId(order.getId());
        dto.setRequestId(order.getRequestId());
        dto.setCashierId(order.getCashier().getId());
        dto.setCashierName(order.getCashier().getName());
        dto.setStatus(order.getStatus().name());
        dto.setSubtotal(order.getSubtotal());
        dto.setDiscount(order.getDiscount());
        dto.setTax(order.getTax());
        dto.setTotal(order.getTotal());
        dto.setRoundOff(order.getRoundOff());
        dto.setCouponCode(order.getCouponCode());
        dto.setCancellationReason(order.getCancellationReason());
        dto.setCreatedAt(order.getCreatedAt());
        dto.setCompletedAt(order.getCompletedAt());

        List<OrderDTO.OrderItemDTO> items = order.getItems().stream()
                .map(item -> {
                    OrderDTO.OrderItemDTO itemDTO = new OrderDTO.OrderItemDTO();
                    itemDTO.setMenuItemId(item.getMenuItem().getId());
                    itemDTO.setMenuItemName(item.getMenuItem().getName());
                    itemDTO.setPrice(item.getPrice());
                    itemDTO.setQuantity(item.getQuantity());
                    itemDTO.setSubtotal(item.getSubtotal());
                    return itemDTO;
                })
                .collect(Collectors.toList());
        dto.setItems(items);

        if (order.getPayment() != null) {
            OrderDTO.PaymentDTO paymentDTO = new OrderDTO.PaymentDTO();
            paymentDTO.setMethod(order.getPayment().getMethod().name());
            paymentDTO.setAmount(order.getPayment().getAmount());
            paymentDTO.setTransactionId(order.getPayment().getTransactionId());
            dto.setPayment(paymentDTO);
        }

        return dto;
    }
}
