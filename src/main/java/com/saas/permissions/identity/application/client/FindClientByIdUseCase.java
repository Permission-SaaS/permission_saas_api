package com.saas.permissions.identity.application.client;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import com.saas.permissions.identity.domain.client.exception.ClientNotFoundException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class FindClientByIdUseCase {

    private final ClientRepository clientRepository;

    public Client execute(UUID clientId) {
        Optional<Client> foundClient = clientRepository.findById(clientId);

        if (foundClient.isEmpty()) {
            throw new ClientNotFoundException();
        }

        return foundClient.get();
    }

}
