package com.saas.permissions.project.infrastructure.project;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface JpaProjectRepository extends JpaRepository<ProjectJpaEntity, UUID> {

    List<ProjectJpaEntity> findByDeletedAtIsNullAndNameContainingIgnoreCaseOrderByNameAsc(String name);
}
