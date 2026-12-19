package com.saas.permissions.billing.api.subscription.mapper;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.saas.permissions.billing.api.subscription.dto.SubscribeToPlanRequest;
import com.saas.permissions.billing.application.subscription.command.SubscribeToPlanCommand;

@Component
public class SubscribeToPlanMapper {

    public SubscribeToPlanCommand map(UUID clientId, SubscribeToPlanRequest request) {
        return new SubscribeToPlanCommand(clientId, request.planId());
    }
}
