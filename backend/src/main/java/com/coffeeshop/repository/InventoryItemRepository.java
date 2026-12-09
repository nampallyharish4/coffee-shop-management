package com.coffeeshop.repository;

import com.coffeeshop.entity.InventoryItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InventoryItem i WHERE i.id = :id")
    Optional<InventoryItem> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") long id);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE InventoryItem i SET i.currentStock = i.currentStock - :quantity, i.updatedAt = :now WHERE i.id = :id AND i.currentStock >= :quantity")
    int deductStock(@org.springframework.data.repository.query.Param("id") long id,
                    @org.springframework.data.repository.query.Param("quantity") java.math.BigDecimal quantity,
                    @org.springframework.data.repository.query.Param("now") java.time.LocalDateTime now);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE InventoryItem i SET i.currentStock = i.currentStock + :quantity, i.updatedAt = :now WHERE i.id = :id")
    int restoreStock(@org.springframework.data.repository.query.Param("id") long id,
                     @org.springframework.data.repository.query.Param("quantity") java.math.BigDecimal quantity,
                     @org.springframework.data.repository.query.Param("now") java.time.LocalDateTime now);

    Optional<InventoryItem> findByName(String name);

    @Query("SELECT i FROM InventoryItem i WHERE i.currentStock < i.reorderLevel")
    List<InventoryItem> findLowStockItems();
    
    @Query("SELECT i FROM InventoryItem i WHERE i.currentStock <= 0")
    List<InventoryItem> findOutOfStockItems();
}
