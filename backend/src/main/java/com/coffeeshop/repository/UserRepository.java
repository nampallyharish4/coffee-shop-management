package com.coffeeshop.repository;

import com.coffeeshop.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    // Lock only the user row, without eager role joins (PostgreSQL/MySQL).
    @org.springframework.data.jpa.repository.Query(value = "SELECT id FROM users WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Long> lockCashierForCheckout(@org.springframework.data.repository.query.Param("id") long id);

    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);
}
