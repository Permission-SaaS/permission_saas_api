package com.saas.permissions.identity.domain.auth.exception;

import com.saas.permissions.shared.domain.exception.ResourceLockedException;

/** Too many wrong passwords in a row: the login is refused until the lock expires. */
public class AccountLockedException extends ResourceLockedException {
    public AccountLockedException() {
        super("Account locked after too many failed logins; try again later");
    }
}
