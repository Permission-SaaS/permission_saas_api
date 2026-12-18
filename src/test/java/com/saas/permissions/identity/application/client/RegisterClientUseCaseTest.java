package com.saas.permissions.identity.application.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.saas.permissions.identity.application.client.command.RegisterClientCommand;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import com.saas.permissions.identity.domain.client.exception.EmailAlreadyInUseException;

@ExtendWith(MockitoExtension.class)
@DisplayName("RegisterClientUseCase")
public class RegisterClientUseCaseTest {

    @Mock
    private ClientRepository clientRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private RegisterClientUseCase useCase;

    private RegisterClientCommand validCommand() {
        return new RegisterClientCommand(
                "Ana Silva", "ana@email.com", "11999990000",
                "password123", null, null);
    }

    @Test
    @DisplayName("should register a new client successfully")
    public void shouldRegisterClientSuccessfully() {
        when(clientRepository.existsByEmail("ana@email.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("hashedPassword");
        when(clientRepository.save(any(Client.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Client registeredClient = useCase.execute(validCommand());

        assertTrue(registeredClient.getName().equals("Ana Silva"));
        assertTrue(registeredClient.getEmail().equals("ana@email.com"));
        assertTrue(registeredClient.getPhone().equals("11999990000"));
        assertTrue(registeredClient.getPasswordHash().equals("hashedPassword"));
        assertTrue(registeredClient.getProvider() == AuthProvider.local);
        assertTrue(registeredClient.getProviderId() == null);
    }

    @Test
    @DisplayName("should store the e-mail trimmed and in lower case")
    public void shouldNormalizeTheEmail() {
        when(clientRepository.existsByEmail("ana@email.com")).thenReturn(false);
        when(clientRepository.save(any(Client.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Client registeredClient = useCase.execute(new RegisterClientCommand(
                "Ana Silva", "  Ana@Email.COM ", null, "password123", null, null));

        assertThat(registeredClient.getEmail()).isEqualTo("ana@email.com");
    }

    @Test
    @DisplayName("should refuse an e-mail already in use, whatever its case")
    public void shouldRefuseADuplicateEmail() {
        when(clientRepository.existsByEmail("ana@email.com")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(new RegisterClientCommand(
                "Ana Silva", "ANA@email.com", null, "password123", null, null)))
                .isInstanceOf(EmailAlreadyInUseException.class);
        verify(clientRepository, never()).save(any(Client.class));
    }

}
