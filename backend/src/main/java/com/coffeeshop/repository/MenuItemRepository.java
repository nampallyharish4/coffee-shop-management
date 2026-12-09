package com.coffeeshop.repository;

import com.coffeeshop.entity.MenuItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {
    @EntityGraph(attributePaths = {"category", "ingredients", "ingredients.inventoryItem"})
    @Query("SELECT m FROM MenuItem m")
    List<MenuItem> findAllWithDetails();

    @EntityGraph(attributePaths = {"category", "ingredients", "ingredients.inventoryItem"})
    List<MenuItem> findWithDetailsByActiveTrue();

    @EntityGraph(attributePaths = {"category", "ingredients", "ingredients.inventoryItem"})
    Optional<MenuItem> findWithDetailsById(Long id);

    List<MenuItem> findByActiveTrue();
    List<MenuItem> findByCategoryId(Long categoryId);
    
    @Query("SELECT m FROM MenuItem m LEFT JOIN FETCH m.ingredients WHERE m.id = :id")
    MenuItem findByIdWithIngredients(Long id);
}
