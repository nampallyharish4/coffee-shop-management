package com.coffeeshop.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;

import javax.crypto.SecretKey;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilsTest {

    private static final String SECRET = "coffee-shop-test-secret-key-at-least-32";
    private JwtUtils jwtUtils;

    @BeforeEach
    void setUp() throws Exception {
        jwtUtils = new JwtUtils();
        setField(jwtUtils, "jwtSecret", SECRET);
        setField(jwtUtils, "jwtExpiration", 60_000L);
    }

    @Test
    void generatesTokenContainingAuthenticatedUsername() {
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                User.withUsername("cashier@example.com").password("encoded").authorities(List.of()).build(),
                null,
                List.of());

        String token = jwtUtils.generateJwtToken(authentication);

        assertTrue(jwtUtils.validateJwtToken(token));
        assertEquals("cashier@example.com", jwtUtils.getUserNameFromJwtToken(token));
    }

    @Test
    void rejectsMalformedToken() {
        assertFalse(jwtUtils.validateJwtToken("not-a-jwt"));
    }

    @Test
    void rejectsTokenSignedWithDifferentSecret() {
        SecretKey otherKey = Keys.hmacShaKeyFor(
                "another-test-secret-key-that-is-at-least-32".getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject("cashier@example.com")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000L))
                .signWith(otherKey)
                .compact();

        assertFalse(jwtUtils.validateJwtToken(token));
    }

    @Test
    void rejectsExpiredToken() {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject("cashier@example.com")
                .issuedAt(new Date(System.currentTimeMillis() - 120_000L))
                .expiration(new Date(System.currentTimeMillis() - 60_000L))
                .signWith(key)
                .compact();

        assertFalse(jwtUtils.validateJwtToken(token));
    }

    @Test
    void rejectsTooShortSigningSecret() throws Exception {
        setField(jwtUtils, "jwtSecret", "short-secret");

        assertThrows(IllegalStateException.class, () -> jwtUtils.generateJwtToken(
                new UsernamePasswordAuthenticationToken(
                        User.withUsername("cashier@example.com").password("encoded").authorities(List.of()).build(),
                        null,
                        List.of())));
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
