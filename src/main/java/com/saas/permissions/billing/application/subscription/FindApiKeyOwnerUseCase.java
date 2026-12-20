package com.saas.permissions.billing.application.subscription;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.saas.permissions.billing.domain.subscription.ApiKeyRepository;
import com.saas.permissions.billing.domain.subscription.Subscription;
import com.saas.permissions.billing.domain.subscription.SubscriptionRepository;

import lombok.RequiredArgsConstructor;

/**
 * Finds the client that owns an active api key: the key points to a subscription, and the subscription to its
 * client. Empty when the key does not match any active key.
 */
@Service
@RequiredArgsConstructor
public class FindApiKeyOwnerUseCase {

    private final ApiKeyRepository apiKeyRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PasswordEncoder passwordEncoder;

    public Optional<UUID> execute(String plainKey) {
        return apiKeyRepository.findAllActive().stream()
                .filter(apiKey -> passwordEncoder.matches(plainKey, apiKey.getKeyHash()))
                .findFirst()
                .flatMap(apiKey -> subscriptionRepository.findById(apiKey.getSubscriptionId()))
                .map(Subscription::getClientId);
    }
}
