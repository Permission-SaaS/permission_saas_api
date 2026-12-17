package com.saas.permissions.identity.application.auth.command;

/** The e-mail and password typed on the login screen. */
public record LoginCommand(String email, String rawPassword) {

    /** Keeps the password out of logs and exception messages. */
    @Override
    public String toString() {
        return "LoginCommand[email=" + email + ", rawPassword=***]";
    }
}
