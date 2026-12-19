package com.saas.permissions.identity.api.client;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.saas.permissions.identity.api.client.dto.ClientResponse;
import com.saas.permissions.identity.api.client.dto.RegisterClientRequest;
import com.saas.permissions.identity.api.client.mapper.ClientResponseMapper;
import com.saas.permissions.identity.api.client.mapper.RegisterClientMapper;
import com.saas.permissions.identity.application.client.RegisterClientUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Only the sign-up. There is no {@code GET /clients} nor {@code GET /clients/{id}}: any logged-in client would read
 * every other client's e-mail. The logged-in client reads itself at {@code GET /auth/me}.
 */
@RestController
@RequestMapping("/clients")
@RequiredArgsConstructor
@Tag(name = "Client", description = "Gerenciamento de clientes")
public class ClientController {

    private final RegisterClientUseCase registerClientUseCase;
    private final RegisterClientMapper registerClientMapper;
    private final ClientResponseMapper clientResponseMapper;

    @PostMapping("/register")
    @Operation(summary = "Registra um novo cliente")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Cliente registrado com sucesso"),
            @ApiResponse(responseCode = "400", description = "Requisição inválida"),
            @ApiResponse(responseCode = "409", description = "Cliente já existe com o mesmo e-mail"),
            @ApiResponse(responseCode = "500", description = "Erro interno do servidor")
    })
    public ResponseEntity<ClientResponse> register(@RequestBody @Valid RegisterClientRequest request) {
        var client = registerClientUseCase.execute(registerClientMapper.map(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(clientResponseMapper.map(client));
    }
}
