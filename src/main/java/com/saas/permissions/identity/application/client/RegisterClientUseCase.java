package com.saas.permissions.identity.application.client;

import com.saas.permissions.identity.application.client.command.RegisterClientCommand;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import com.saas.permissions.identity.domain.client.exception.EmailAlreadyInUseException;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RegisterClientUseCase {

    private final ClientRepository clientRepository;
    private final PasswordEncoder passwordEncoder;

    public Client execute(RegisterClientCommand command) {

        String email = Client.normalizeEmail(command.email());

        if (clientRepository.existsByEmail(email)) {
            throw new EmailAlreadyInUseException(email);
        }

        String passwordHash = (command.rawPassword() != null)
                ? passwordEncoder.encode(command.rawPassword())
                : null;

        Client client = Client.builder()
                .name(command.name())
                .email(email)
                .phone(command.phone())
                .passwordHash(passwordHash)
                .provider(command.provider() != null ? command.provider() : AuthProvider.local)
                .providerId(command.providerId())
                .build();

        return clientRepository.save(client);
    }
}
