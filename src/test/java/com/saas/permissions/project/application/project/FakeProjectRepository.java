package com.saas.permissions.project.application.project;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.saas.permissions.project.domain.project.Project;
import com.saas.permissions.project.domain.project.ProjectRepository;

/** An in-memory {@link ProjectRepository} for the use case tests of this package. */
class FakeProjectRepository implements ProjectRepository {

    private final Map<UUID, Project> projects = new LinkedHashMap<>();

    @Override
    public Project save(Project project) {
        projects.put(project.getId(), project);
        return project;
    }

    @Override
    public Optional<Project> findById(UUID id) {
        return Optional.ofNullable(projects.get(id));
    }

    @Override
    public Optional<Project> findByIdAndClientId(UUID id, UUID clientId) {
        return findById(id).filter(project -> clientId.equals(project.getClientId()));
    }

    @Override
    public List<Project> searchByName(UUID clientId, String name) {
        String term = name == null ? "" : name.strip().toLowerCase();

        return projects.values().stream()
                .filter(project -> clientId.equals(project.getClientId()))
                .filter(project -> project.getDeletedAt() == null)
                .filter(project -> project.getName().toLowerCase().contains(term))
                .sorted(Comparator.comparing(Project::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    public void deleteById(UUID id) {
        projects.remove(id);
    }

    boolean contains(UUID id) {
        return projects.containsKey(id);
    }
}
