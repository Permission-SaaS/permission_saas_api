package com.saas.permissions.permission.infrastructure;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.saas.permissions.billing.application.subscription.FindApiKeyOwnerUseCase;
import com.saas.permissions.permission.domain.ApiKeyValidator;

import lombok.RequiredArgsConstructor;

/**
 * Implementa a porta {@link ApiKeyValidator} chamando o use case de
 * {@code billing} — comunicação entre módulos via use case, nunca via
 * repositório de outro módulo direto (docs/ARCHITECTURE.md).
 */
@Component
@RequiredArgsConstructor
public class BillingApiKeyValidator implements ApiKeyValidator {

    private final FindApiKeyOwnerUseCase findApiKeyOwnerUseCase;

    @Override
    public Optional<UUID> findOwner(String apiKey) {
        return findApiKeyOwnerUseCase.execute(apiKey);
    }
}
