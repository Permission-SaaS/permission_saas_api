package com.saas.permissions.shared.domain.exception;

/**
 * The resource exists but is locked for now, such as an account blocked after too many failed logins. Answers 423.
 */
public abstract class ResourceLockedException extends DomainException {
    protected ResourceLockedException(String message) {
        super(message);
    }
}
