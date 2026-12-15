package com.saas.permissions.identity.infrastructure.client;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaClientRepository extends JpaRepository<ClientJpaEntity, UUID> {

    boolean existsByEmail(String email);

    java.util.Optional<ClientJpaEntity> findByEmail(String email);
}