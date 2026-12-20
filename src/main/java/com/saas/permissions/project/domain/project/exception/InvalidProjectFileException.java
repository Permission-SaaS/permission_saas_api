package com.saas.permissions.project.domain.project.exception;

import com.saas.permissions.shared.domain.exception.InvalidDataException;

/** A project file that breaks a rule of the project: the file is refused whole, and nothing is created. */
public class InvalidProjectFileException extends InvalidDataException {
    public InvalidProjectFileException(String reason) {
        super("Invalid project file: " + reason);
    }
}
