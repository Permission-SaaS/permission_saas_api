package com.saas.permissions.project.domain.route.exception;

import com.saas.permissions.shared.domain.exception.InvalidDataException;

public class InvalidRouteDataException extends InvalidDataException {
    public InvalidRouteDataException(String field, String reason) {
        super("Invalid route data: '" + field + "' " + reason);
    }
}
