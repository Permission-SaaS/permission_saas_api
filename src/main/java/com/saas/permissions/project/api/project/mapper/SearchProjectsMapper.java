package com.saas.permissions.project.api.project.mapper;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.saas.permissions.project.api.project.dto.SearchProjectsRequest;
import com.saas.permissions.project.application.project.query.SearchProjectsQuery;

@Component
public class SearchProjectsMapper {

    public SearchProjectsQuery map(UUID clientId, SearchProjectsRequest request) {
        return new SearchProjectsQuery(
                clientId,
                request.name(),
                request.onlyActive());
    }
}
