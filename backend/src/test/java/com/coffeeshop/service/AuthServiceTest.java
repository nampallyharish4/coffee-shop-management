package com.coffeeshop.service;

import com.coffeeshop.dto.JwtResponse;
import com.coffeeshop.dto.LoginRequest;
import com.coffeeshop.security.JwtUtils;
import com.coffeeshop.security.UserDetailsImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock private AuthenticationManager authenticationManager;
    @Mock private JwtUtils jwtUtils;
    @Mock private Authentication authentication;
    @InjectMocks private AuthService authService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authenticateUserReturnsJwtAndUserDetails() {
        LoginRequest request = new LoginRequest();
        request.setEmail("alex@example.com");
        request.setPassword("secret");
        UserDetailsImpl userDetails = new UserDetailsImpl(
                7L, "Alex Smith", "alex@example.com", "hash", true,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("ROLE_CASHIER")));
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(jwtUtils.generateJwtToken(authentication)).thenReturn("signed.jwt.token");

        JwtResponse response = authService.authenticateUser(request);

        assertEquals("signed.jwt.token", response.getToken());
        assertEquals("Bearer", response.getType());
        assertEquals(7L, response.getId());
        assertEquals("Alex Smith", response.getName());
        assertEquals("alex@example.com", response.getEmail());
        assertEquals(List.of("ROLE_ADMIN", "ROLE_CASHIER"), response.getRoles());
        assertSame(authentication, SecurityContextHolder.getContext().getAuthentication());
        verify(authenticationManager).authenticate(argThat(token ->
                "alex@example.com".equals(token.getPrincipal())
                        && "secret".equals(token.getCredentials())));
        verify(jwtUtils).generateJwtToken(authentication);
    }

    @Test
    void authenticateUserPropagatesInvalidCredentialsWithoutGeneratingToken() {
        LoginRequest request = new LoginRequest();
        request.setEmail("alex@example.com");
        request.setPassword("wrong");
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Invalid credentials"));

        assertThrows(BadCredentialsException.class, () -> authService.authenticateUser(request));

        verify(jwtUtils, never()).generateJwtToken(any(Authentication.class));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
