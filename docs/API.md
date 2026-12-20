# API — Permission SaaS

Cada endpoint implementado do `permission-service` (porta 8080): método, path, request/response e um exemplo de `curl`. Os endpoints do `audit-service` e o contrato da fila `audit.events` estão na [documentação dele](https://github.com/Permission-SaaS/permission_saas_audit/blob/main/docs/API.md); o endpoint do Config Server, no [README do `permission_saas_config`](https://github.com/Permission-SaaS/permission_saas_config#readme).

A coleção Postman do sistema está no [repositório guarda-chuva](https://github.com/Permission-SaaS/permission_saas), em `docs/postman/permission-saas.postman_collection.json`, com asserções em cada requisição. Os endpoints desta aplicação estão na pasta `2. permission_saas_api (8080)`, uma subpasta por módulo, e usam os dados que a pasta `1. Fluxo completo` cria (`accessToken` → `planId` → `apiKey` → `projectId`): o passo `2b` entra com o cliente cadastrado, e a coleção manda o token como Bearer nas rotas protegidas. Como rodar a coleção pelo newman: `docs/RUNNING.md` do guarda-chuva, seção "Coleção do Postman".

## Formato padrão de erro

Todo erro (em qualquer endpoint) é tratado por `shared/api/GlobalExceptionHandler` e devolvido no mesmo formato (`ErrorResponse`):

```json
{
  "status": 404,
  "error": "Not Found",
  "message": "Client not found",
  "timestamp": "2026-07-10T12:00:00Z"
}
```

| Situação | Status |
|---|---|
| Recurso não encontrado por id — categoria `ResourceNotFoundException`, lançada como `ClientNotFoundException`/`PlanNotFoundException` | `404 Not Found` |
| Regra de negócio violada — categoria `BusinessRuleException`, lançada como `EmailAlreadyInUseException`/`PaymentDeclinedException`/`ActiveSubscriptionExistsException` | `409 Conflict` |
| Falha de validação `@Valid` no request DTO, corpo malformado ou valor que não converte (um id que não é UUID) | `400 Bad Request` |
| Dado que quebra uma regra do domínio — categoria `InvalidDataException`, lançada como `InvalidProjectDataException`/`InvalidRouteDataException`/`InvalidProjectFileException` | `400 Bad Request` |
| Access token ausente, adulterado ou vencido — escrito pelo `SecurityErrorHandler`, antes de chegar a um controller | `401 Unauthorized` |
| Refresh token recusado, ou e-mail ou senha errados no login — categoria `AuthenticationFailedException` | `401 Unauthorized` |
| Conta bloqueada por tentativas erradas de login — categoria `ResourceLockedException` | `423 Locked` |
| URL inexistente | `404 Not Found` |
| Método HTTP não suportado no endpoint | `405 Method Not Allowed` |
| `Content-Type` não aceito (ex.: `text/plain` onde se espera JSON) | `415 Unsupported Media Type` |
| Import de projeto sem `Content-Length` ou acima do limite de tamanho | `411 Length Required` / `413 Content Too Large` |
| Qualquer erro não mapeado | `500 Internal Server Error` |

Ver `docs/ARCHITECTURE.md` → "Tratamento de exceções" para detalhes de implementação.

---

## `identity`

### `POST /clients/register`

Cadastra um novo `Client`.

**Request** (`RegisterClientRequest`):
```json
{
  "name": "Jairo Neto",
  "email": "jairo@example.com",
  "phone": "11999999999",
  "rawPassword": "senha123",
  "provider": "local",
  "providerId": null
}
```

**Response** `201 Created` (`ClientResponse`):
```json
{
  "id": "8f14e45f-ceea-4c72-8a13-000000000000",
  "name": "Jairo Neto",
  "email": "jairo@example.com",
  "phone": "11999999999",
  "provider": "local",
  "providerId": null,
  "status": "active",
  "emailVerified": false,
  "blocked": false,
  "loginAttempts": 0,
  "blockExpiresAt": null,
  "emailVerifiedAt": null,
  "lastLoginAt": null,
  "createdAt": "2026-07-04T12:00:00Z",
  "updatedAt": "2026-07-04T12:00:00Z",
  "deletedAt": null
}
```

O `email` é guardado sem espaços nas pontas e em minúsculas: `Jairo@Example.com` e `jairo@example.com` são a mesma conta. A `rawPassword` é obrigatória, com 8 a 72 caracteres (72 bytes é o máximo que o BCrypt lê).

**Erros:** `400 Bad Request` para `name` ou `rawPassword` vazios, senha fora do tamanho ou e-mail inválido; `409 Conflict` se o `email` já estiver em uso, em qualquer combinação de maiúsculas (`existsByEmail` → `EmailAlreadyInUseException`).

```bash
curl -X POST http://localhost:8080/clients/register \
  -H "Content-Type: application/json" \
  -d '{"name":"Jairo Neto","email":"jairo@example.com","phone":"11999999999","rawPassword":"senha123"}'
```

**Não há `GET /clients` nem `GET /clients/{clientId}`.** Os dois saíram no bloco 3 da Full Stack, porque qualquer cliente logado leria o e-mail de todos os outros. O cliente logado se lê em `GET /auth/me`, e o `id` dele é o `sub` do access token: nenhum endpoint recebe mais o `clientId` no corpo.

---

### Sessão: `/auth`

O login e o refresh devolvem o **access token** no corpo e gravam o **refresh token** num cookie; o logout revoga o refresh e apaga o cookie. Os três são públicos: entram pela senha ou pelo cookie, e um `Authorization: Bearer` mandado junto é ignorado. Só o `GET /auth/me` exige o access token. O fluxo, a rotação e a detecção de reuso estão em `docs/DOMAIN.md` → `RefreshToken`.

**Corpo da resposta do login e do refresh** (`TokenResponse`):
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 900
}
```

`expiresIn` é a duração do access token em segundos (`app.jwt.access-token-ttl`, 15 minutos). O token vai em toda requisição protegida, no cabeçalho `Authorization: Bearer <accessToken>`.

**O cookie** (cabeçalho `Set-Cookie`):
```
refresh_token=<valor>; Path=/api/auth; Max-Age=604800; Expires=...; Secure; HttpOnly; SameSite=Strict
```

| Atributo | Por quê |
|---|---|
| `HttpOnly` | o JavaScript da página não lê o cookie, então um script injetado (XSS) não o rouba |
| `Secure` | só viaja em HTTPS; o navegador trata `localhost` como seguro |
| `SameSite=Strict` | fica fora de qualquer requisição que outro site dispare (CSRF) |
| `Path=/api/auth` | só vai para os endpoints de sessão. É o caminho que o **navegador** vê: o front chama `/api/auth/...`, e o proxy (o Vite em dev, o nginx no Docker) tira o `/api`. Configurável em `app.auth.refresh-cookie-path` |
| `Max-Age` | o tempo até o refresh vencer (7 dias, `app.jwt.refresh-token-ttl`) |

**Chamando direto na porta 8080** (curl, Postman), o caminho é `/auth/...`, e um *cookie jar* não devolve um cookie de `Path=/api/auth`. Nesses clientes, o cookie vai à mão: `-b 'refresh_token=<valor>'` no curl, ou o cabeçalho `Cookie` no Postman. Pelo front (`http://localhost:3000/api/auth/...`), o cookie volta sozinho.

---

### `POST /auth/login`

Confere o e-mail (sem diferenciar maiúsculas) e a senha e inicia uma sessão (uma família nova de refresh tokens). Só entra um cliente `local`, ativo, não excluído e com senha. Cinco senhas erradas seguidas bloqueiam a conta por 15 minutos; o bloqueio vence sozinho, e um login certo zera a contagem.

**Request** (`LoginRequest`):
```json
{
  "email": "jairo@example.com",
  "password": "senha123"
}
```

**Response** `200 OK` (`TokenResponse`, acima) e o cookie `refresh_token`.

**Erros:** `400 Bad Request` para e-mail inválido ou campo vazio; `401 Unauthorized` (`"Invalid e-mail or password"`) para e-mail inexistente, senha errada ou conta que não pode entrar, com a **mesma** mensagem em todos os casos, para a resposta não revelar quais e-mails têm conta; `423 Locked` para uma conta bloqueada, mesmo com a senha certa.

```bash
curl -i -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"jairo@example.com","password":"senha123"}'
```

---

### `POST /auth/refresh`

Troca o refresh token do cookie por um novo (o antigo nunca mais serve) e devolve um access token novo. Sem corpo.

**Response** `200 OK` (`TokenResponse`) e um cookie `refresh_token` novo.

**Erros:** `401 Unauthorized` (`"Invalid or expired refresh token"`) para cookie ausente, token desconhecido, vencido, revogado ou reusado, e para um cliente desativado ou excluído depois do login. Um token reusado também revoga a sessão inteira (a família).

```bash
curl -i -X POST http://localhost:8080/auth/refresh -b 'refresh_token=<valor do Set-Cookie>'
```

---

### `POST /auth/logout`

Revoga a sessão do refresh token (a família inteira) e apaga o cookie. Sem corpo.

**Response** `204 No Content` e um `Set-Cookie` com `refresh_token=` vazio e `Max-Age=0`, que faz o navegador apagar o cookie. Responde `204` também sem cookie ou com um token desconhecido: a sessão já não existe.

```bash
curl -i -X POST http://localhost:8080/auth/logout -b 'refresh_token=<valor>'
```

---

### `GET /auth/me`

Devolve o cliente dono do access token (o `sub` do JWT).

**Response** `200 OK` (`ClientResponse`, mesmo formato do `POST /clients/register`).

**Erros:** `401 Unauthorized` sem access token ou com um adulterado ou vencido; `404 Not Found` se o cliente não existir mais.

```bash
curl http://localhost:8080/auth/me -H "Authorization: Bearer <accessToken>"
```

---

## `billing`

### `POST /plans`

Cadastra um `Plan`. Exige o access token, de qualquer cliente logado: ainda não existe papel de administrador, e essa é uma limitação conhecida.

**Request** (`RegisterPlanRequest`): `name` (obrigatório), `description`, `maxProjects`, `maxUsersPerProject`, `price` (obrigatório, positivo).

**Response** `201 Created` (`PlanResponse`).

> Até a disciplina de Spring Boot este era o único endpoint de criação que devolvia **200**, e a divergência estava registrada aqui como conhecida. Corrigida na disciplina de microsserviços: agora os quatro endpoints de criação (`POST /clients/register`, `POST /subscriptions`, `POST /projects` e este) devolvem **201 Created**, e a coleção Postman assere 201.

**Erros:** `500 Internal Server Error` se o `name` já existir — a constraint `uq_plans_name` estoura no banco e não há exceção de domínio correspondente, então cai no handler genérico. O correto seria `409 Conflict` via uma `PlanNameAlreadyInUseException`; registrado como pendência.

```bash
curl -X POST http://localhost:8080/plans \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Pro","description":"Plano padrão","maxProjects":10,"maxUsersPerProject":50,"price":99.90}'
```

---

### `GET /plans`

Lista todos os planos cadastrados, ativos ou não (`FindAllPlansUseCase`).

**Response** `200 OK` — array de `PlanResponse`, no mesmo formato do `GET /plans/{planId}` abaixo. Sem planos, devolve `[]`.

```bash
curl http://localhost:8080/plans
```

---

### `GET /plans/{planId}`

Busca um `Plan` pelo id.

**Response** `200 OK` (`PlanResponse`):
```json
{
  "id": "3f2504e0-4f89-11d3-9a0c-000000000000",
  "name": "pro",
  "maxProjects": 10,
  "maxUsersPerProject": 50,
  "price": 99.90,
  "active": true
}
```

**Erros:** `404 Not Found` se `planId` não existir (`FindPlanByIdUseCase` → `PlanNotFoundException`).

```bash
curl http://localhost:8080/plans/3f2504e0-4f89-11d3-9a0c-000000000000
```

---

### `POST /subscriptions`

Assina um `Plan` para o cliente logado, o `sub` do access token. Cobra via `PaymentGateway` (simulado); se aprovado, ativa a `Subscription` e gera uma `ApiKey`.

**Request** (`SubscribeToPlanRequest`). Desde o bloco 3 da Full Stack o corpo não tem mais o `clientId`; um `clientId` enviado é ignorado:
```json
{
  "planId": "3f2504e0-4f89-11d3-9a0c-000000000000"
}
```

**Response** `201 Created` (`SubscriptionResponse`):
```json
{
  "subscriptionId": "b1a2c3d4-0000-0000-0000-000000000000",
  "status": "active",
  "startsAt": "2026-07-04T12:00:00Z",
  "expiresAt": "2026-08-04T12:00:00Z",
  "apiKey": "sk_1a2b3c4d5e6f..."
}
```

**Importante:** `apiKey` só aparece em texto puro nesta resposta. Depois disso só o hash (`keyHash`) é persistido — não há endpoint para recuperar a chave em claro novamente.

**Erros:** `401` sem o access token; `400` sem o `planId`; `404 Not Found` se o `planId` não existir (`FindPlanByIdUseCase` → `PlanNotFoundException`) ou se o cliente do token tiver sido removido depois do login (`FindClientByIdUseCase` → `ClientNotFoundException`); `409 Conflict` se o pagamento for recusado — marca a `Subscription` como `canceled`/rejeitada e lança `PaymentDeclinedException` (sem gerar `ApiKey`); `409 Conflict` se o `Client` já possuir uma `Subscription` `active` (dentro do prazo) para o **mesmo** `planId` (`ActiveSubscriptionExistsException`, mensagem `"Client already has an active subscription to this plan..."`).

> **Pendência — `402 Payment Required` para pagamento recusado.** Hoje os dois conflitos deste
> endpoint devolvem **409**, porque `ActiveSubscriptionExistsException` e `PaymentDeclinedException`
> estendem a mesma `BusinessRuleException` e o `GlobalExceptionHandler` mapeia a família inteira
> para `409 Conflict`.
>
> Só um dos dois é realmente um conflito. `409` significa que a requisição conflita com o **estado
> atual do recurso** — é exatamente o caso de "já existe assinatura ativa para este plano". Um
> pagamento recusado não conflita com estado nenhum: é uma operação externa que falhou, e o código
> que existe para isso é `402 Payment Required`.
>
> A correção é um handler específico, que passa na frente do handler da família por ser mais
> específico:
>
> ```java
> @ExceptionHandler(PaymentDeclinedException.class)
> ResponseEntity<ErrorResponse> handlePaymentDeclined(PaymentDeclinedException ex) {
>     return build(HttpStatus.PAYMENT_REQUIRED, ex.getMessage());
> }
> ```
>
> Alcance da mudança: `shared/api/GlobalExceptionHandler.java`, o parágrafo de erros acima e o
> `@ApiResponse` do `SubscriptionController` (o exemplo "Pagamento recusado" sairia do 409 para um
> 402 próprio). A coleção Postman **não** é afetada — nenhum request dela exercita pagamento
> recusado nem assinatura duplicada.

**Troca de plano:** se o `Client` já possuir uma `Subscription` `active` para um plano **diferente**, ela é automaticamente marcada `canceled` (e sua `ApiKey` revogada) antes de ativar a nova — ver invariante em `docs/DOMAIN.md`.

```bash
curl -X POST http://localhost:8080/subscriptions \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"planId":"3f2504e0-4f89-11d3-9a0c-000000000000"}'
```

---

## `permission`

### `POST /validate-permission`

Valida se uma ApiKey pode acessar uma rota (`httpMethod` + `route`) de um projeto com um determinado cargo.

> **Nota de contrato.** O nome deste recurso destoa do resto da API, que é organizada por
> substantivo no plural (`/clients`, `/plans`, `/projects`). O formato coerente seria
> `POST /permissions/validate`. A renomeação está registrada como trabalho futuro e **não foi
> aplicada de propósito**: esta URL é citada como evidência entregue nos documentos congelados
> das duas disciplinas anteriores, que não podem ser editados. Trocá-la agora tornaria aquela
> evidência incorreta sem render nada em troca. Roda a `Chain of Responsibility` descrita em `docs/PATTERNS.md`: `ApiKeyValidationHandler` → `TokenValidationHandler` → `RoleRouteValidationHandler`. A chain para no primeiro handler que negar.

**Request** (`ValidatePermissionRequest`):
```json
{
  "apiKey": "sk_78dad83cea33462aba966523f184ddce",
  "projectId": "0d2b1f9c-1111-2222-3333-444455556666",
  "role": "ADMIN",
  "httpMethod": "GET",
  "route": "/orders"
}
```

| Campo | Regra (Bean Validation) |
|---|---|
| `apiKey` | `@NotBlank` |
| `projectId` | `@NotNull` — identifica o projeto dono da rota |
| `role` | `@NotBlank`, até 80 caracteres |
| `httpMethod` | `@NotBlank` e um de `GET`, `POST`, `PUT`, `PATCH`, `DELETE` (case-insensitive) |
| `route` | `@NotBlank`, até 255 caracteres, precisa começar com `/` |

**Response** `200 OK` (`PermissionValidationResponse`):
```json
{
  "granted": true,
  "reason": "granted"
}
```

**Erros:** `400 Bad Request` quando algum campo acima falha na validação. Note que uma negativa de permissão **não** é erro: devolve `200` com `granted: false`.

**Motivos de negativa possíveis**, na ordem em que a chain os produz (no código, o enum `permission/domain/DenialReason`; o texto abaixo é o contrato):

| `reason` | Handler | Significado |
|---|---|---|
| `invalid or inactive api key` | `ApiKeyValidationHandler` | a ApiKey não existe ou foi revogada em `billing` |
| `project not found or inactive` | `ApiKeyValidationHandler` | o projeto não é do cliente dono da ApiKey: é de outro cliente, não existe ou foi excluído. O motivo é o mesmo de um projeto inexistente, para a resposta não confirmar que o projeto de outro cliente existe |
| `project not found or inactive` | `RoleRouteValidationHandler` | o projeto é do dono da chave, mas está inativo |
| `route not registered in the project` | `RoleRouteValidationHandler` | não há rota com esse `httpMethod` + `route` no projeto |
| `route is inactive` | `RoleRouteValidationHandler` | a rota existe mas está desativada |
| `role not registered in the project` | `RoleRouteValidationHandler` | não há cargo com esse nome no projeto |
| `role is inactive` | `RoleRouteValidationHandler` | o cargo existe mas está desativado |
| `role has no active grant on this route` | `RoleRouteValidationHandler` | cargo e rota existem no projeto, mas não há concessão (`RoleRoute`) ativa ligando os dois |

`TokenValidationHandler` continua concedendo sempre: ele representa um 2º fator do **usuário final** do sistema do cliente, que ainda não existe — ver `docs/PATTERNS.md`. O JWT do painel não é esse fator: ele identifica o cliente que administra os projetos, e este endpoint não o recebe. A ApiKey é a única credencial aqui, e só abre os projetos do próprio dono (bloco 3 da Full Stack).

> **Ordem das checagens:** chave → dono do projeto → projeto ativo → rota → cargo → concessão. O último motivo é o mais comum em operação: o cargo e a rota existem, mas ninguém concedeu o acesso. Conceda com `POST /projects/{projectId}/roles/{roleId}/routes/{routeId}`.

```bash
curl -X POST http://localhost:8080/validate-permission \
  -H "Content-Type: application/json" \
  -d '{"apiKey":"sk_78dad...","projectId":"0d2b1f9c-1111-2222-3333-444455556666","role":"ADMIN","httpMethod":"GET","route":"/orders"}'
```

---

## `project`

Servidos por quatro controllers, um por sub-recurso: `ProjectController` (`/projects`), `RoleController` (`/projects/{projectId}/roles`), `RouteController` (`/projects/{projectId}/routes`) e `RoleRouteController` (`/projects/{projectId}/roles/{roleId}/routes`). Todos operam sobre PostgreSQL via `ProjectRepositoryAdapter` (Spring Data JPA) — nas etapas 2-3 o mesmo contrato era servido por um `Map` em memória, sem que a API mudasse.

**Regra de dono.** Desde o bloco 3 da disciplina Full Stack, todo `/projects` exige o access token e só enxerga os projetos do cliente logado, que é o `sub` do token. O projeto de outro cliente responde `404`, com o mesmo corpo de um id que não existe: quem pergunta não descobre nem que o id existe. O mesmo vale para os sub-recursos: cargos, rotas, concessões e o import de rotas de um projeto de outro cliente também respondem `404`.

**Exclusão é lógica.** `DELETE` marca `deletedAt`; a partir daí o projeto responde `404` em qualquer leitura, como se não existisse. Não há endpoint para restaurar. Para apagar de vez existe `DELETE /projects/{projectId}/purge`, que remove a linha e, em cascata, seus cargos e rotas.

### `GET /projects`

Lista os projetos não excluídos do cliente logado, em ordem alfabética.

**Query params** (todos opcionais, `SearchProjectsRequest`): `name` (trecho do nome, ignora maiúsculas, máx. 120 caracteres) e `onlyActive` (`true`/`false`).

**Response** `200 OK` — array de `ProjectResponse`:
```json
[
  {
    "id": "0d2b1f9c-0000-0000-0000-000000000000",
    "clientId": "8f14e45f-ceea-4c72-8a13-000000000000",
    "name": "Portal Interno",
    "description": "Portal administrativo",
    "maxRoles": 5,
    "active": true,
    "createdAt": "2026-08-29T22:00:00Z",
    "updatedAt": null,
    "roles": [
      {
        "id": "1a1a1a1a-0000-0000-0000-000000000000",
        "projectId": "0d2b1f9c-0000-0000-0000-000000000000",
        "name": "ADMIN",
        "description": "Acesso total",
        "active": true,
        "createdAt": "2026-08-29T22:00:00Z",
        "updatedAt": null
      }
    ],
    "routes": [
      {
        "id": "2b2b2b2b-0000-0000-0000-000000000000",
        "projectId": "0d2b1f9c-0000-0000-0000-000000000000",
        "name": "Listar usuários",
        "httpMethod": "GET",
        "path": "/users",
        "description": "Listagem paginada",
        "active": true,
        "createdAt": "2026-08-29T22:00:00Z",
        "updatedAt": null
      }
    ]
  }
]
```

**Serialização do 1-N:** o pai embute os filhos; cada filho referencia o pai por `projectId` (UUID), nunca por objeto. É o que evita referência circular sem precisar de `@JsonIgnore`.

```bash
curl "http://localhost:8080/projects?name=portal&onlyActive=true" -H "Authorization: Bearer <accessToken>"
```

---

### `GET /projects/{projectId}`

**Response** `200 OK` (`ProjectResponse`). **Erros:** `404 Not Found` se o projeto não existir, estiver excluído ou for de outro cliente (`ProjectNotFoundException`).

```bash
curl http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000 -H "Authorization: Bearer <accessToken>"
```

---

### `POST /projects`

Cria um projeto do cliente logado.

**Request** (`CreateProjectRequest`):
```json
{
  "name": "Portal do Cliente",
  "description": "Portal de autoatendimento",
  "maxRoles": 5
}
```

Validações: `name` obrigatório, máx. 120; `description` máx. 500; `maxRoles` obrigatório, mínimo 1.

O dono vem do token. Até o bloco 3 da Full Stack o corpo tinha um `clientId` obrigatório, e qualquer um criava projeto em nome de qualquer cliente, até de um que não existia; hoje um `clientId` mandado no corpo é ignorado, e a resposta traz o do token.

**Response** `201 Created` (`ProjectResponse`) + header `Location: /projects/{id}`. **Erros:** `400 Bad Request` em dados inválidos.

```bash
curl -X POST http://localhost:8080/projects \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Portal do Cliente","description":"Portal de autoatendimento","maxRoles":5}'
```

---

### `PUT /projects/{projectId}`

Alteração **parcial**: campo ausente ou nulo mantém o valor atual; string em branco é recusada.

**Request** (`UpdateProjectRequest`): `name`, `description`, `maxRoles` — todos opcionais.

**Response** `200 OK` (`ProjectResponse`). **Erros:** `400` em dados inválidos; `404` se o projeto não existir, estiver excluído ou for de outro cliente; `409 Conflict` se `maxRoles` for menor que a quantidade de cargos já cadastrados (`PlanLimitExceededException`).

```bash
curl -X PUT http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000 \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Portal do Cliente v2","maxRoles":8}'
```

---

### `DELETE /projects/{projectId}`

Exclusão lógica (`deletedAt`).

**Response** `204 No Content`. **Erros:** `404 Not Found` se o projeto não existir, for de outro cliente **ou já tiver sido excluído** — o segundo `DELETE` devolve 404, não 409.

```bash
curl -X DELETE http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000 -i -H "Authorization: Bearer <accessToken>"
```

---

### `DELETE /projects/{projectId}/purge`

Remoção definitiva (hard delete). Apaga a linha de `projects` e, em cascata, todos os cargos e rotas do projeto — pela FK `ON DELETE CASCADE` no banco e pelo `orphanRemoval = true` do `@OneToMany`.

Diferente do `DELETE` simples, funciona também sobre um projeto **já excluído logicamente**: é o caminho para tirar do banco o que a exclusão lógica apenas escondeu.

**Response** `204 No Content`. **Erros:** `404 Not Found` se não houver projeto com esse id do cliente logado. A regra de dono vale aqui também: sem ela, qualquer cliente logado apagaria de vez o projeto de outro.

```bash
curl -X DELETE http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000/purge -i -H "Authorization: Bearer <accessToken>"
```

---

### `GET /projects/{projectId}/export`

Baixa o projeto inteiro num arquivo JSON: os dados do projeto, as rotas, os cargos e, em cada cargo, as rotas que ele pode chamar (as concessões **ativas**; uma revogada é histórico e fica de fora). Feito na disciplina Full Stack (bloco 5), para os itens 9–12 da rubrica.

**Response** `200 OK` (`ProjectFile`), com `Content-Disposition: attachment; filename="<nome-do-projeto>.json"` (sem acentos, em minúsculas, com `-` entre as palavras):

```json
{
  "format": "permission-saas/project",
  "version": 1,
  "exportedAt": "2026-12-21T09:00:00-03:00",
  "name": "Loja virtual",
  "description": "API da loja",
  "maxRoles": 5,
  "routes": [
    { "name": "Listar pedidos", "httpMethod": "GET", "path": "/orders", "description": null },
    { "name": "Criar pedido", "httpMethod": "POST", "path": "/orders", "description": null }
  ],
  "roles": [
    {
      "name": "Atendente",
      "description": null,
      "grants": [ { "httpMethod": "GET", "path": "/orders" } ]
    }
  ]
}
```

O arquivo **não leva ids nem o dono**: o import sempre cria tudo novo, para o cliente do token, e uma concessão aponta a rota pelo método e pelo `path`, que são únicos no projeto. As rotas saem ordenadas por `path` e método, e os cargos por nome, então dois exports do mesmo projeto só diferem no `exportedAt`. `format` e `version` identificam o arquivo; a versão sobe quando o formato mudar de um jeito que um import antigo não leia.

**Erros:** `401` sem token ou com token adulterado ou vencido; `404 Not Found` se o projeto não existir, estiver excluído ou for de outro cliente, pela mesma regra de dono das outras leituras.

```bash
curl -OJ http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000/export -H "Authorization: Bearer <accessToken>"
```

---

### `POST /projects/import`

Cria um projeto **novo** do cliente logado a partir de um arquivo do export. Nada do que já existe muda: o arquivo não tem ids, e um `clientId` no arquivo é ignorado.

**Request:** o `ProjectFile` acima, como `application/json`. Validações:

- `format` igual a `permission-saas/project` e `version` igual a `1`;
- projeto: `name` obrigatório, máx. 120; `description` máx. 500; `maxRoles` obrigatório, mínimo 1;
- `routes`: obrigatória, até 500; cada rota com `name` (obrigatório, máx. 80), `httpMethod` (um dos cinco), `path` (obrigatório, máx. 255) e `description` (máx. 255);
- `roles`: obrigatória, até 100; cada cargo com `name` (obrigatório, máx. 80), `description` (máx. 255) e `grants` (obrigatória, até 500), e cada concessão com `httpMethod` e `path`.

O `ImportProjectUseCase` monta o projeto pelos métodos do próprio agregado (`addRoute`, `addRole`, `grantRouteToRole`), então o arquivo passa pelas mesmas regras das telas: as rotas são normalizadas como no `POST /projects/{projectId}/routes`, e o projeto não pode ter rota nem cargo repetido, nem mais cargos que o `maxRoles`. Uma concessão precisa apontar uma rota do próprio arquivo. O projeto inteiro só é gravado no fim, então um arquivo recusado não deixa nada para trás.

**Limite de tamanho:** o corpo pode ter até 1 MB (`app.project-import.max-size`). Um interceptor (`ImportSizeLimitInterceptor`) olha o `Content-Length` antes de o Spring ler o corpo e recusa o arquivo maior sem ler nada dele. Um corpo sem `Content-Length` (enviado em pedaços) também é recusado, porque o tamanho dele só se sabe depois de ler tudo; navegador, Postman e curl sempre mandam o cabeçalho. Um projeto exportado tem poucos KB.

**Response** `201 Created` (`ProjectResponse`) + header `Location: /projects/{id}`. **Erros:**

| Situação | Status |
|---|---|
| Sem token, ou token adulterado ou vencido (antes de olhar o arquivo) | `401` |
| JSON malformado, fora do formato ou com campo inválido (a mensagem diz qual, ex.: `routes[0].path: must not be blank`) | `400` |
| Arquivo que quebra uma regra do projeto: rota ou cargo repetido, mais cargos que o `maxRoles`, concessão para uma rota que não está no arquivo (`InvalidProjectFileException`) | `400` |
| Corpo sem `Content-Length` | `411` |
| Corpo acima de 1 MB | `413` |

```bash
curl -X POST http://localhost:8080/projects/import \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  --data-binary @loja-virtual.json
```

---

### `POST /projects/{projectId}/roles`

Adiciona um cargo ao projeto. O cargo nasce **sem nenhuma rota liberada** — quem libera é `POST /projects/{projectId}/roles/{roleId}/routes/{routeId}`.

`RoleResponse` traz o campo `permissions` com as concessões **ativas** do cargo, o que faz o `GET /projects/{projectId}` mostrar o grafo completo `Project → Role → RoleRoute` numa única resposta.

**Request** (`AddRoleRequest`): `name` (obrigatório, máx. 80), `description` (máx. 255).

**Response** `201 Created` (`RoleResponse`). **Erros:** `400` em dados inválidos; `404` se o projeto não existir, estiver excluído ou for de outro cliente; `409 Conflict` se já existir cargo com o mesmo nome — comparação ignora maiúsculas (`RoleAlreadyExistsException`) — ou se o limite `maxRoles` do projeto já tiver sido atingido (`PlanLimitExceededException`).

```bash
curl -X POST http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000/roles \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"name":"ADMIN","description":"Acesso total"}'
```

---

### `POST /projects/{projectId}/routes`

Adiciona uma rota protegida ao projeto.

**Request** (`AddRouteRequest`): `name` (obrigatório, máx. 80), `path` (obrigatório, precisa começar com `/`, máx. 255), `httpMethod` (obrigatório, um de `GET|POST|PUT|PATCH|DELETE`, ignora maiúsculas), `description` (máx. 255).

A rota é criada pelo `Route.create`, com as mesmas regras do import de CSV e do import de projeto: espaços nas pontas saem, o método vai para maiúsculas e o `path` perde a `/` final. Duas rotas com o mesmo método e o mesmo `path`, ignorando maiúsculas e a `/` final, são a mesma rota: `/orders/` e `/Orders` batem com `/orders`, aqui e na validação de permissão.

**Response** `201 Created` (`RouteResponse`). **Erros:** `400` em dados inválidos; `404` se o projeto não existir, estiver excluído ou for de outro cliente; `409 Conflict` se já existir a mesma rota (`RouteAlreadyExistsException`).

```bash
curl -X POST http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000/routes \
  -H "Authorization: Bearer <accessToken>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Listar usuários","path":"/users","httpMethod":"GET","description":"Listagem paginada"}'
```

---

### `GET /projects/{projectId}/routes`

Lista as rotas do projeto, ordenadas por `path`.

**Query param** (opcional): `httpMethod` — filtra por método, ignorando maiúsculas.

**Response** `200 OK` — array de `RouteResponse`. **Erros:** `404` se o projeto não existir, estiver excluído ou for de outro cliente.

```bash
curl "http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000/routes?httpMethod=GET" -H "Authorization: Bearer <accessToken>"
```

### `POST /projects/{projectId}/routes/import`

Importa rotas em lote a partir de um CSV, com Spring Batch (ADR-014, no [log de ADRs](https://github.com/Permission-SaaS/permission_saas/blob/main/docs/ARCHITECTURE.md)). O job lê o arquivo em lotes (*chunks*) de 10 linhas, normaliza cada linha, descarta a que não serve e grava as demais pelo mesmo caso de uso do `POST /projects/{projectId}/routes`. Cada lote é uma transação.

**Request:** `multipart/form-data`, com o arquivo no campo `file` (`RouteImportRequest`). O CSV tem cabeçalho e as colunas `name`, `httpMethod`, `path` e `description`, **nessa ordem**. O cabeçalho é pulado sem ser lido, então cada coluna é identificada pela posição, não pelo nome. Exemplo em `docs/postman/rotas-exemplo.csv`, no repositório guarda-chuva:

```csv
name,httpMethod,path,description
Listar pedidos,GET,/orders,Lista os pedidos do cliente
Criar pedido,post,/orders,Cria um pedido
Detalhar pedido,GET,orders/{id},Detalhe de um pedido
```

**Separador:** vírgula ou ponto e vírgula, que é como o Excel em português salva CSV, porque usa a vírgula como separador decimal. Antes de disparar o job, o `BatchRouteImporter` olha a primeira linha não vazia do arquivo: se ela tiver `;`, o separador é `;`; senão, `,`. O separador escolhido vai para o job como o parâmetro `delimiter`.

**Encoding:** UTF-8 (com ou sem BOM, como o Excel salva na opção "CSV UTF-8") ou Windows-1252, como o Excel salva "CSV (separado por vírgulas)" no Windows. O `BatchRouteImporter` tenta decodificar o arquivo inteiro em UTF-8 estrito: se conseguir, é UTF-8; se não, Windows-1252. O resultado vai para o job como o parâmetro `encoding`. Sem essa detecção, um arquivo em Windows-1252 era importado sem erro, mas com cada acento trocado por `�`. Um valor que contenha o separador vai entre aspas (`"Lista, com vírgula"`). O mesmo exemplo com ponto e vírgula está em `docs/postman/rotas-exemplo-ponto-e-virgula.csv`, também no guarda-chuva:

```csv
name;httpMethod;path;description
Listar pedidos;GET;/orders;Lista os pedidos do cliente
```

**Tratamento de cada linha** (`RouteImportProcessor`):

- cada linha passa pelo `Route.create`, o mesmo do `POST /projects/{projectId}/routes`: espaços nas pontas são removidos, o método vai para maiúsculas, o `path` ganha a `/` inicial se faltar e perde a `/` final;
- a linha é **descartada** se o `name` ou o `path` estiverem vazios, se o método não for `GET`, `POST`, `PUT`, `PATCH` ou `DELETE`, se um campo passar do tamanho da coluna (`name` até 80, `path` e `description` até 255), ou se a rota (método + `path`) já existir no projeto ou já tiver aparecido antes no arquivo. Até a Full Stack, um nome longo demais derrubava o lote inteiro no commit, e as linhas seguintes nem eram lidas;
- uma linha com o número errado de colunas é **pulada**, até 10 por importação; acima disso, a importação falha. Uma linha em branco também conta como pulada.

**Response** `200 OK` — `RouteImportResponse`. `discarded` soma as linhas descartadas e as puladas:

```json
{ "executionId": 1, "status": "COMPLETED", "read": 16, "imported": 12, "discarded": 4 }
```

Importar o mesmo arquivo de novo não duplica nada: todas as rotas já existem, e a resposta vem com `imported: 0`. Um arquivo vazio também não é erro: a resposta vem com `read: 0`.

**Erros:** `400` sem o campo `file`; `404` se o projeto não existir, estiver excluído ou for de outro cliente.

```bash
# da raiz do guarda-chuva
curl -F "file=@docs/postman/rotas-exemplo.csv" -H "Authorization: Bearer <accessToken>" \
  http://localhost:8080/projects/0d2b1f9c-0000-0000-0000-000000000000/routes/import
```

Cada execução fica registrada nas tabelas do Spring Batch (`batch_job_execution`, `batch_step_execution`), com status e contadores. No Postman: pasta `6. Spring Batch`, que cria e remove os próprios projetos e importa os dois CSVs.

---

### `POST /projects/{projectId}/roles/{roleId}/routes/{routeId}`

Concede ao cargo o acesso a uma rota do projeto. É o que faz o `POST /validate-permission` responder `granted: true` para o par.

Sem corpo — os três identificadores estão no caminho.

**Response** `201 Created` (`RolePermissionResponse`):
```json
{
  "id": "9186e7bd-432a-421f-85f5-fca210cb6ef1",
  "roleId": "c83819ba-ff47-4c37-b365-8c3de198a6f9",
  "routeId": "24eb7f5f-1962-4abb-bac7-0e70a143347f",
  "active": true,
  "grantedAt": "2026-08-31T21:41:19.514367458-03:00",
  "revokedAt": null
}
```

**Erros:**

| Status | Quando |
|---|---|
| `404` | o projeto, o cargo ou a rota não existe — ou a rota/cargo pertence a outro projeto, ou o projeto a outro cliente |
| `409` | o cargo já tem uma concessão **ativa** nessa rota |

```bash
curl -X POST http://localhost:8080/projects/$PROJ/roles/$ROLE/routes/$ROUTE -H "Authorization: Bearer <accessToken>"
```

---

### `DELETE /projects/{projectId}/roles/{roleId}/routes/{routeId}`

Revoga o acesso. **Não apaga a linha** — grava `revokedAt`, preservando o registro de que aquele cargo teve acesso e até quando. É o que sustenta a pergunta de auditoria "quando o cargo X deixou de poder acessar a rota Y".

Depois de revogar, conceder de novo cria uma **nova** linha; as duas convivem no histórico, e só a última fica ativa.

**Response** `204 No Content`. **Erros:** `404 Not Found` se não houver concessão ativa — inclusive num segundo `DELETE` seguido — ou se o projeto for de outro cliente.

```bash
curl -X DELETE http://localhost:8080/projects/$PROJ/roles/$ROLE/routes/$ROUTE -i -H "Authorization: Bearer <accessToken>"
```

---

### `GET /projects/{projectId}/roles/{roleId}/routes`

Lista as concessões do cargo, da mais recente para a mais antiga.

| Query param | Default | Efeito |
|---|---|---|
| `includeRevoked` | `false` | com `true`, devolve também as concessões já revogadas — é a visão de histórico |

**Response** `200 OK` — lista de `RolePermissionResponse`. **Erros:** `404 Not Found` se o projeto ou o cargo não existir, ou se o projeto for de outro cliente.

```bash
# só o que vale agora
curl "http://localhost:8080/projects/$PROJ/roles/$ROLE/routes" -H "Authorization: Bearer <accessToken>"

# histórico completo
curl "http://localhost:8080/projects/$PROJ/roles/$ROLE/routes?includeRevoked=true" -H "Authorization: Bearer <accessToken>"
```

---

## `audit`

### `GET /audit-events`

Lista a trilha de auditoria, do evento mais recente para o mais antigo. **Desde 30/09/2026 é um repasse:** a aplicação principal valida os filtros e repassa a consulta ao [`GET /audit-events` do `audit-service`](https://github.com/Permission-SaaS/permission_saas_audit/blob/main/docs/API.md#get-audit-events) pelo cliente OpenFeign `AuditClient`. Os eventos chegam lá pelo Observer `AuditLogListener`, que reage ao `PermissionValidatedEvent` publicado a cada `POST /validate-permission` e publica cada validação na [fila `audit.events`](https://github.com/Permission-SaaS/permission_saas_audit/blob/main/docs/API.md#mensageria--fila-auditevents-rabbitmq), consumida pelo serviço — ver `docs/PATTERNS.md`.

> **Limitação conhecida (A35, bloco 3 da Full Stack):** o endpoint exige o token, mas ainda **não filtra pelo dono**: qualquer cliente logado lê a trilha de todos os projetos. A regra de dono do bloco 3 não chegou ao módulo `audit`; o filtro pelos projetos do cliente precisa ir até o `audit-service`. Está na fila de folga do `AUDITORIA.md` da disciplina e é trabalho futuro.

**Query params** (todos opcionais, `SearchAuditEventsRequest`): `type` (`PERMISSION_CHECK` ou `PROJECT_LIFECYCLE`, sem diferenciar maiúsculas), `projectId` (UUID), `onlyDenied` (`true` devolve só as validações negadas), `from` e `to` (ISO-8601 com fuso, ex.: `2026-09-01T00:00:00Z`; os dois limites entram no resultado). Um limite sozinho vale como "a partir de" ou "até". `onlyDenied=true` com `type=PROJECT_LIFECYCLE` devolve lista vazia — evento de ciclo de vida nunca é negado.

Os filtros são aplicados pelo `audit-service`, no banco dele, por consulta JPQL (ADR-009, no [log de ADRs](https://github.com/Permission-SaaS/permission_saas/blob/main/docs/ARCHITECTURE.md)). `from` e `to` seguem para o serviço convertidos para UTC (`Instant`), então um fuso positivo enviado aqui não chega lá como `+` na URL.

**Response** `200 OK` — array de `AuditEventResponse`:
```json
[
  {
    "id": "e24dd619-da77-46c7-b8ab-956d90d0ad71",
    "type": "PERMISSION_CHECK",
    "projectId": "d13b3f47-8988-46bf-9061-f66dcecb3d04",
    "occurredAt": "2026-10-01T01:14:31.175821Z",
    "description": "NEGADO GET /passo-9 para o cargo 'ADMIN' — invalid or inactive api key (762.892476 ms)"
  }
]
```

**Um DTO para toda a hierarquia:** no `audit-service`, `AuditEvent` é abstrata e tem duas subclasses (`PermissionCheckEvent`, `ProjectLifecycleEvent`). O que as distingue chega pronto em `type` e `description`, ambos polimórficos (`type()` e `describe()`), então a API expõe a herança sem precisar de um DTO por subclasse. A aplicação principal só repassa esses campos (modelo de leitura `AuditTrailEntry`).

**Erros:**

- `400 Bad Request` se `type` não for um dos valores conhecidos, se `from` estiver no futuro ou se `from` for posterior a `to` (`InvalidAuditPeriodException`). Os três são checados **aqui**, antes de chamar o serviço: como qualquer falha do Feign vira `503`, deixar o serviço rejeitar devolveria "serviço fora do ar" para um erro de quem chamou.
- `503 Service Unavailable` se o `audit-service` estiver fora do ar ou não responder em 2s (`AuditTrailUnavailableException`):

```json
{ "status": 503, "error": "Service Unavailable", "message": "Audit service is unavailable", "timestamp": "..." }
```

A subpasta `Consumidor fora do ar (manual)`, em `5. RabbitMQ` no Postman, reproduz o cenário inteiro. Com o serviço parado, a validação de permissão segue respondendo `200`, a mensagem dela espera na fila e a consulta devolve este `503`. Com o serviço religado, a trilha mostra o evento do período fora do ar, que não se perdeu.

```bash
curl "http://localhost:8080/audit-events?onlyDenied=true"
curl "http://localhost:8080/audit-events?onlyDenied=true&from=2026-09-01T00:00:00Z&to=2026-09-30T23:59:59Z"
```

> Use `Z` ou um fuso negativo (`-03:00`) na URL. Um `+` sem codificação (`%2B`) chega ao servidor como espaço e a data não é reconhecida.
