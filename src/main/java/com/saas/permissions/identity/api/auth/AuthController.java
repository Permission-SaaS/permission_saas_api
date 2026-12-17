package com.saas.permissions.identity.api.auth;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.saas.permissions.identity.api.auth.dto.LoginRequest;
import com.saas.permissions.identity.api.auth.dto.TokenResponse;
import com.saas.permissions.identity.api.auth.mapper.TokenResponseMapper;
import com.saas.permissions.identity.api.client.dto.ClientResponse;
import com.saas.permissions.identity.api.client.mapper.ClientResponseMapper;
import com.saas.permissions.identity.application.auth.AuthTokens;
import com.saas.permissions.identity.application.auth.LoginUseCase;
import com.saas.permissions.identity.application.auth.RefreshSessionUseCase;
import com.saas.permissions.identity.application.auth.RevokeRefreshTokenUseCase;
import com.saas.permissions.identity.application.auth.command.LoginCommand;
import com.saas.permissions.identity.application.client.FindClientByIdUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * The session. Login and refresh answer the access token in the body and the refresh token in an {@code HttpOnly}
 * cookie; the logout revokes the refresh token and deletes the cookie. All three are public (see
 * {@code SecurityConfig}): they authenticate with the password or the cookie, not with the access token. Only
 * {@code GET /auth/me} needs it.
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "Auth", description = "Login, sessão e cliente logado")
public class AuthController {

    private final LoginUseCase loginUseCase;
    private final RefreshSessionUseCase refreshSessionUseCase;
    private final RevokeRefreshTokenUseCase revokeRefreshTokenUseCase;
    private final FindClientByIdUseCase findClientByIdUseCase;
    private final TokenResponseMapper tokenResponseMapper;
    private final ClientResponseMapper clientResponseMapper;
    private final RefreshTokenCookies refreshTokenCookies;

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Entra com e-mail e senha: devolve o access token e grava o refresh token no cookie")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Login feito"),
            @ApiResponse(responseCode = "400", description = "Requisição inválida"),
            @ApiResponse(responseCode = "401", description = "E-mail ou senha errados"),
            @ApiResponse(responseCode = "423", description = "Conta bloqueada por tentativas erradas"),
            @ApiResponse(responseCode = "500", description = "Erro interno do servidor")
    })
    public ResponseEntity<TokenResponse> login(@RequestBody @Valid LoginRequest request) {
        AuthTokens tokens = loginUseCase.execute(new LoginCommand(request.email(), request.password()));
        return withSession(tokens);
    }

    @PostMapping("/refresh")
    @SecurityRequirements
    @Operation(summary = "Troca o refresh token do cookie por um novo e devolve um novo access token")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Sessão renovada"),
            @ApiResponse(responseCode = "401", description = "Cookie ausente, ou refresh token inválido, vencido, revogado ou reusado"),
            @ApiResponse(responseCode = "500", description = "Erro interno do servidor")
    })
    public ResponseEntity<TokenResponse> refresh(
            @CookieValue(name = RefreshTokenCookies.NAME, required = false) String refreshToken) {
        return withSession(refreshSessionUseCase.execute(refreshToken));
    }

    @PostMapping("/logout")
    @SecurityRequirements
    @Operation(summary = "Revoga a sessão do refresh token e apaga o cookie")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Sessão encerrada, mesmo sem cookie ou com um token desconhecido"),
            @ApiResponse(responseCode = "500", description = "Erro interno do servidor")
    })
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshTokenCookies.NAME, required = false) String refreshToken) {
        revokeRefreshTokenUseCase.execute(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.clear().toString())
                .build();
    }

    @GetMapping("/me")
    @Operation(summary = "Retorna o cliente dono do access token")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cliente retornado com sucesso"),
            @ApiResponse(responseCode = "401", description = "Access token ausente, inválido ou vencido"),
            @ApiResponse(responseCode = "404", description = "Cliente não encontrado"),
            @ApiResponse(responseCode = "500", description = "Erro interno do servidor")
    })
    public ResponseEntity<ClientResponse> me(@AuthenticationPrincipal Jwt jwt) {
        // The sub claim is the client's id (JwtAccessTokenIssuer); the signature guarantees it came from us.
        var client = findClientByIdUseCase.execute(UUID.fromString(jwt.getSubject()));
        return ResponseEntity.ok(clientResponseMapper.map(client));
    }

    private ResponseEntity<TokenResponse> withSession(AuthTokens tokens) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.issue(tokens.refreshToken()).toString())
                .body(tokenResponseMapper.map(tokens.accessToken()));
    }
}
