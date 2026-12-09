package com.coffeeshop.repository;

import com.coffeeshop.entity.Order;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    @EntityGraph(attributePaths = {"cashier", "items", "items.menuItem", "payment"})
    @Query("SELECT o FROM Order o")
    List<Order> findAllWithDetails();

    @EntityGraph(attributePaths = {"cashier", "items", "items.menuItem", "payment"})
    List<Order> findWithDetailsByStatus(Order.OrderStatus status);

    @EntityGraph(attributePaths = {"cashier", "items", "items.menuItem", "payment"})
    Optional<Order> findWithDetailsById(Long id);

    List<Order> findByStatus(Order.OrderStatus status);

    @Query("SELECT SUM(o.total), COUNT(o) FROM Order o " +
           "WHERE o.createdAt BETWEEN :start AND :end AND o.status = :status")
    Object[] findSalesSummary(@Param("start") LocalDateTime start,
                              @Param("end") LocalDateTime end,
                              @Param("status") Order.OrderStatus status);

    @Query("SELECT o.cashier.id, o.cashier.name, " +
           "COUNT(CASE WHEN o.status = :completedStatus THEN o.id END), " +
           "SUM(CASE WHEN o.status = :completedStatus THEN o.total END) " +
           "FROM Order o WHERE o.createdAt BETWEEN :start AND :end " +
           "GROUP BY o.cashier.id, o.cashier.name")
    List<Object[]> findStaffPerformanceByDateRange(@Param("start") LocalDateTime start,
                                                    @Param("end") LocalDateTime end,
                                                    @Param("completedStatus") Order.OrderStatus completedStatus);
    
    @Query("SELECT o FROM Order o WHERE o.createdAt BETWEEN :start AND :end")
    List<Order> findByDateRange(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
    
    @Query("SELECT o FROM Order o WHERE o.cashier.id = :cashierId AND o.createdAt BETWEEN :start AND :end")
    List<Order> findByCashierAndDateRange(@Param("cashierId") Long cashierId, 
                                          @Param("start") LocalDateTime start, 
                                          @Param("end") LocalDateTime end);
    
    @Query("SELECT COUNT(o) FROM Order o WHERE o.cashier.id = :userId AND o.createdAt BETWEEN :start AND :end")
    Long countOrdersByUserAndDateRange(@Param("userId") Long userId, 
                                       @Param("start") LocalDateTime start, 
                                       @Param("end") LocalDateTime end);
}
