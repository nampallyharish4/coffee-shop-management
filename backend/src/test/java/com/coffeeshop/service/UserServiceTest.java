package com.coffeeshop.service;

import com.coffeeshop.dto.UserDTO;
import com.coffeeshop.entity.Role;
import com.coffeeshop.entity.User;
import com.coffeeshop.exception.ResourceNotFoundException;
import com.coffeeshop.repository.RoleRepository;
import com.coffeeshop.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    @Mock private UserRepository userRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @InjectMocks private UserService userService;

    private User existingUser() {
        User user = new User();
        user.setId(5L);
        user.setName("Alex Smith");
        user.setEmail("alex@example.com");
        user.setPassword("old-hash");
        user.setActive(true);
        Role role = new Role(1L, Role.RoleName.ROLE_CASHIER);
        user.setRoles(Set.of(role));
        return user;
    }

    private UserDTO request() {
        UserDTO dto = new UserDTO();
        dto.setName("Alex Smith");
        dto.setEmail("alex@example.com");
        dto.setPassword("StrongPass1!");
        return dto;
    }

    @Test
    void getAllUsersMapsUserAndRoleFields() {
        when(userRepository.findAll()).thenReturn(java.util.List.of(existingUser()));

        UserDTO result = userService.getAllUsers().get(0);

        assertEquals(5L, result.getId());
        assertEquals("Alex Smith", result.getName());
        assertEquals("alex@example.com", result.getEmail());
        assertTrue(result.getActive());
        assertEquals(Set.of("ROLE_CASHIER"), result.getRoles());
    }

    @Test
    void getUserByIdThrowsWhenMissing() {
        when(userRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.getUserById(404L));
    }

    @Test
    void createUserEncodesPasswordAndAssignsResolvedRoles() {
        UserDTO request = request();
        request.setRoles(Set.of("ROLE_ADMIN"));
        Role role = new Role(2L, Role.RoleName.ROLE_ADMIN);
        when(userRepository.existsByEmail("alex@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass1!")).thenReturn("encoded-password");
        when(roleRepository.findByName(Role.RoleName.ROLE_ADMIN)).thenReturn(Optional.of(role));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(5L);
            return saved;
        });

        UserDTO result = userService.createUser(request);

        assertEquals(5L, result.getId());
        assertTrue(result.getActive());
        assertEquals(Set.of("ROLE_ADMIN"), result.getRoles());
        verify(userRepository).save(argThat(user ->
                "encoded-password".equals(user.getPassword()) && user.getRoles().contains(role)));
    }

    @Test
    void createUserRejectsMissingPassword() {
        UserDTO request = request();
        request.setPassword(null);
        assertThrows(IllegalArgumentException.class, () -> userService.createUser(request));
        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void createUserRejectsDuplicateEmailBeforeEncodingOrSaving() {
        when(userRepository.existsByEmail("alex@example.com")).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> userService.createUser(request()));

        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void createUserThrowsWhenRequestedRoleDoesNotExist() {
        UserDTO request = request();
        request.setRoles(Set.of("ROLE_BARISTA"));
        when(userRepository.existsByEmail("alex@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass1!")).thenReturn("encoded");
        when(roleRepository.findByName(Role.RoleName.ROLE_BARISTA)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.createUser(request));

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void updateUserKeepsExistingPasswordWhenNoNewPasswordProvided() {
        User existing = existingUser();
        UserDTO request = request();
        request.setPassword(null);
        request.setActive(false);
        when(userRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserDTO result = userService.updateUser(5L, request);

        assertEquals("old-hash", existing.getPassword());
        assertFalse(result.getActive());
        assertEquals("Alex Smith", result.getName());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void updateUserEncodesNewPasswordAndReplacesRoles() {
        User existing = existingUser();
        UserDTO request = request();
        request.setRoles(Set.of("ROLE_BARISTA"));
        Role barista = new Role(3L, Role.RoleName.ROLE_BARISTA);
        when(userRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode("StrongPass1!")).thenReturn("new-hash");
        when(roleRepository.findByName(Role.RoleName.ROLE_BARISTA)).thenReturn(Optional.of(barista));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserDTO result = userService.updateUser(5L, request);

        assertEquals("new-hash", existing.getPassword());
        assertEquals(Set.of("ROLE_BARISTA"), result.getRoles());
        verify(userRepository).save(existing);
    }

    @Test
    void updateUserThrowsWhenRequestedRoleDoesNotExist() {
        User existing = existingUser();
        UserDTO request = request();
        request.setPassword(null);
        request.setRoles(Set.of("ROLE_ADMIN"));
        when(userRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(roleRepository.findByName(Role.RoleName.ROLE_ADMIN)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.updateUser(5L, request));

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void deleteUserDeletesExistingUser() {
        when(userRepository.existsById(5L)).thenReturn(true);

        userService.deleteUser(5L);

        verify(userRepository).deleteById(5L);
    }

    @Test
    void deleteUserThrowsWhenMissing() {
        when(userRepository.existsById(404L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> userService.deleteUser(404L));

        verify(userRepository, never()).deleteById(anyLong());
    }
}
