package com.coffeeshop.config;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@Profile("dev")
public class DevelopmentRootController {
    @GetMapping("/")
    public ResponseEntity<Map<String, Object>> root() {
        return ResponseEntity.ok(Map.of(
                "service", "coffee-shop-backend",
                "status", "running",
                "frontend", "http://localhost:3000",
                "health", "/actuator/health/readiness"
        ));
    }
}
