package com.coffeeshop.security;

import com.coffeeshop.entity.Role;
import com.coffeeshop.entity.User;
import com.coffeeshop.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserDetailsServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserDetailsServiceImpl userDetailsService;

    @Test
    void loadsUserAndMapsRoleAuthorities() {
        Role role = new Role(1L, Role.RoleName.ROLE_CASHIER);
        User user = new User();
        user.setId(7L);
        user.setName("Test Cashier");
        user.setEmail("cashier@example.com");
        user.setPassword("hashed-password");
        user.setActive(true);
        user.setRoles(new HashSet<>(Set.of(role)));
        when(userRepository.findByEmail("cashier@example.com")).thenReturn(Optional.of(user));

        UserDetails details = userDetailsService.loadUserByUsername("cashier@example.com");

        assertInstanceOf(UserDetailsImpl.class, details);
        assertEquals("cashier@example.com", details.getUsername());
        assertTrue(details.isEnabled());
        assertTrue(details.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_CASHIER")));
        assertEquals("hashed-password", details.getPassword());
        verify(userRepository).findByEmail("cashier@example.com");
    }

    @Test
    void loadsInactiveUserAsDisabled() {
        User user = new User();
        user.setId(8L);
        user.setName("Inactive User");
        user.setEmail("inactive@example.com");
        user.setPassword("hashed-password");
        user.setActive(false);
        user.setRoles(new HashSet<>());
        when(userRepository.findByEmail("inactive@example.com")).thenReturn(Optional.of(user));

        UserDetails details = userDetailsService.loadUserByUsername("inactive@example.com");

        assertFalse(details.isEnabled());
    }

    @Test
    void throwsUsernameNotFoundWhenEmailDoesNotExist() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> userDetailsService.loadUserByUsername("missing@example.com"));

        verify(userRepository).findByEmail("missing@example.com");
    }
}
