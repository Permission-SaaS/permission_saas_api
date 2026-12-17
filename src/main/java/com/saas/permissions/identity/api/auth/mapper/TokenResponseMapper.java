package com.saas.permissions.identity.api.auth.mapper;

import org.springframework.stereotype.Component;

import com.saas.permissions.identity.api.auth.dto.TokenResponse;
import com.saas.permissions.identity.domain.auth.AccessToken;
import com.saas.permissions.shared.domain.Mapper;

@Component
public class TokenResponseMapper implements Mapper<AccessToken, TokenResponse> {

    private static final String TOKEN_TYPE = "Bearer";

    @Override
    public TokenResponse map(AccessToken accessToken) {
        return new TokenResponse(accessToken.value(), TOKEN_TYPE, accessToken.lifetime().toSeconds());
    }
}
