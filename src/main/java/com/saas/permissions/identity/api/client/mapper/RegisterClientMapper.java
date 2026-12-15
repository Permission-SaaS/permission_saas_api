package com.saas.permissions.identity.api.client.mapper;

import com.saas.permissions.identity.api.client.dto.RegisterClientRequest;
import com.saas.permissions.identity.application.client.command.RegisterClientCommand;
import com.saas.permissions.shared.domain.Mapper;
import org.springframework.stereotype.Component;

@Component
public class RegisterClientMapper implements Mapper<RegisterClientRequest, RegisterClientCommand> {

    @Override
    public RegisterClientCommand map(RegisterClientRequest request) {
        return new RegisterClientCommand(
                request.name(),
                request.email(),
                request.phone(),
                request.rawPassword(),
                request.provider(),
                request.providerId());
    }
}
