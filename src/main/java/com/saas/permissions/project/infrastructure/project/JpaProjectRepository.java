package com.saas.permissions.project.infrastructure.project;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface JpaProjectRepository extends JpaRepository<ProjectJpaEntity, UUID> {

    Optional<ProjectJpaEntity> findByIdAndClientId(UUID id, UUID clientId);

    List<ProjectJpaEntity> findByClientIdAndDeletedAtIsNullAndNameContainingIgnoreCaseOrderByNameAsc(
            UUID clientId, String name);
}
