package com.saas.permissions.identity.domain.client;

import java.util.Optional;
import java.util.UUID;

public interface ClientRepository {

    boolean existsByEmail(String email);

    boolean existsById(UUID id);

    Optional<Client> findByEmail(String email);

    Optional<Client> findById(UUID id);

    Client save(Client client);
}