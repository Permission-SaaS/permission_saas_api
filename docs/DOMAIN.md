# Domínio — Permission SaaS

Glossário das entidades, value objects e invariantes de negócio. Fonte de referência: o `docs/DER.pdf` do [repositório guarda-chuva](https://github.com/Permission-SaaS/permission_saas). Os números de ADR citados apontam para o [log de ADRs](https://github.com/Permission-SaaS/permission_saas/blob/main/docs/ARCHITECTURE.md).

---

## `identity`

### Client

Cliente da plataforma — dono de projetos e assinante de um plano.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `name` | String | — |
| `email` | String | único sem diferenciar maiúsculas de minúsculas (índice único em `lower(email)`, migration V13); guardado sem espaços nas pontas e em minúsculas (`Client.normalizeEmail`) |
| `phone` | String | opcional |
| `passwordHash` | String | nulo quando o login é via `provider` OAuth |
| `provider` / `providerId` | `AuthProvider` enum / String | `local`, `google`, `facebook`, `github` |
| `status` | `ClientStatus` enum | `active`, `inactive`, `blocked`, `deleted`, `pending` |
| `emailVerified`, `blocked`, `loginAttempts` | boolean / boolean / int | controle de acesso |
| `blockExpiresAt`, `emailVerifiedAt`, `lastLoginAt` | timestamp | — |
| `createdAt`, `updatedAt`, `deletedAt` | timestamp | soft delete via `deletedAt` |

**Bloqueio por tentativas de login** (métodos do `Client`, que recebem o "agora" do `Clock`, para o teste escolher a hora):
- `recordFailedLogin(now)`: soma uma tentativa; na quinta seguida (`MAX_FAILED_LOGINS`), marca `blocked` e `blockExpiresAt` = agora + 15 minutos (`LOCK_DURATION`). Um bloqueio já vencido zera a contagem antes de somar.
- `isLocked(now)`: bloqueado e o bloqueio ainda não venceu. Depois que vence, a conta volta sozinha.
- `recordSuccessfulLogin(now)`: zera as tentativas e o bloqueio e grava o `lastLoginAt`.
- `canSignIn()`: `status` `active` e sem `deletedAt`. O login e o refresh usam esta regra; o bloqueio por tentativas vale só no login.

O `blocked` e o `blockExpiresAt` são esse bloqueio temporário; o `status` `blocked` é outra coisa (um bloqueio administrativo, ainda sem uso).

**Limitação:** duas tentativas erradas ao mesmo tempo podem contar como uma (as duas leem o mesmo número e gravam o mesmo resultado). O efeito é dar uma ou duas tentativas a mais antes do bloqueio.

### RefreshToken

Um refresh token da sessão de um cliente (`identity/domain/auth/`, tabela `refresh_tokens`, migration V12). O access token é um JWT e não fica no banco; o refresh fica, para poder ser girado e revogado.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK, gerado pelo banco |
| `clientId` | UUID | FK → `Client` (`ON DELETE CASCADE`) |
| `familyId` | UUID | igual em todos os tokens que nasceram do mesmo login |
| `tokenHash` | String | SHA-256 do token em hexadecimal (64 caracteres), único; nunca o token em si |
| `createdAt`, `expiresAt` | timestamp | `expiresAt` = criação + `app.jwt.refresh-token-ttl` (7 dias) |
| `usedAt` | timestamp | preenchido quando o token é girado; nulo enquanto não foi usado |
| `revokedAt` | timestamp | preenchido no logout ou quando o reuso revoga a família |

O token que o cliente guarda é o `RefreshTokenSecret`: 32 bytes aleatórios em Base64URL, sem significado. Ele só existe em texto puro no instante em que nasce (`IssuedRefreshToken`, que vai para o cookie); depois, só o hash.

**Por que SHA-256, e não BCrypt como na senha e na `ApiKey`:** uma senha é curta e adivinhável, então o hash dela precisa ser lento para resistir à força bruta. O refresh é aleatório e longo demais para ser adivinhado, então um hash rápido basta; e, por ser determinístico, deixa achar o token pelo hash com uma consulta no índice, sem o problema da `ApiKey` descrito em [Limitações conhecidas](#a-validação-da-apikey-fica-mais-lenta-a-cada-cliente).

**Invariantes:**
- **Rotação:** um refresh serve para um refresh só. O `RotateRefreshTokenUseCase` marca o atual como usado e emite outro da mesma família. A marcação é um `UPDATE ... WHERE used_at IS NULL AND revoked_at IS NULL`, atômico: de duas requisições com o mesmo token ao mesmo tempo, só uma ganha.
- **Detecção de reuso:** um token que chega já usado foi copiado ou é uma cópia velha do dono. A API não sabe qual dos dois, então revoga a família inteira, registra um aviso no log e responde 401; os dois precisam fazer login de novo. Perder a corrida acima conta como reuso.
- **Recusa:** token ausente, desconhecido, vencido, revogado ou reusado respondem todos 401 com a mesma mensagem (`InvalidRefreshTokenException`), para a resposta não revelar quais tokens existem.
- **Logout:** o `RevokeRefreshTokenUseCase` revoga a família do token. Um token ausente ou desconhecido não é erro: a sessão já não existe.
- **Cliente desativado:** o `RefreshSessionUseCase` (o `POST /auth/refresh`) confere o cliente depois da rotação. Se ele não está mais `active`, ou foi excluído, a família é revogada e o refresh responde 401. O bloqueio por tentativas de login fica de fora de propósito: ele protege a senha, e, se também encerrasse sessões, qualquer um derrubaria um cliente digitando senhas erradas com o e-mail dele.

**Limitações:** os tokens vencidos ou revogados não são apagados (uma limpeza periódica é trabalho futuro). Duas abas que façam o refresh exatamente ao mesmo tempo com o mesmo cookie disparam a detecção de reuso e perdem a sessão; o front do bloco 4 evita isso fazendo um refresh por vez.

### AccessToken

O JWT que o cliente manda em toda requisição protegida (`identity/domain/auth/`). É um valor, não uma entidade: **não fica no banco** e não pode ser revogado; só vence. Por isso dura pouco (`app.jwt.access-token-ttl`, 15 minutos), e é o refresh que mantém a sessão.

| Campo | Tipo | Observação |
|---|---|---|
| `value` | String | o JWT assinado com HS256 (cabeçalho `alg` e `typ`, claims `sub`, `iat` e `exp`) |
| `issuedAt`, `expiresAt` | timestamp | os claims `iat` e `exp`, em segundos inteiros, como no token |

O `sub` é o id do `Client`: é dele que os controllers tiram o cliente logado. Quem emite é a porta `AccessTokenIssuer`, implementada pelo `JwtAccessTokenIssuer` na infrastructure, para o domínio e os casos de uso não dependerem do Spring Security.

---

## `billing`

### Plan

Plano contratável. Define os limites que `project` deve respeitar ao criar projetos/cargos.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `name` | String | — |
| `maxProjects` | int | limite de projetos simultâneos do cliente |
| `maxUsersPerProject` | int | limite de `EndUser` por projeto |
| `price` | BigDecimal | valor simulado (sem gateway real) |
| `active` | boolean | planos inativos não podem ser assinados |
| `createdAt` | timestamp | — |

### Subscription

Vínculo entre um `Client` e um `Plan`. Gera a `ApiKey` usada pelo módulo `permission`.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `clientId` | UUID | FK → `Client` |
| `planId` | UUID | FK → `Plan` |
| `status` | `SubscriptionStatus` enum | `pending`, `active`, `canceled`, `expired` |
| `startsAt`, `expiresAt` | timestamp | período de vigência |
| `createdAt` | timestamp | — |

**Invariante:** uma `ApiKey` só é gerada por uma `Subscription` com `status = active` — aplicado em `SubscribeToPlanUseCase`.

**Invariante:** um `Client` não pode ter duas `Subscription` com `status = active` ao mesmo tempo — aplicado em `SubscribeToPlanUseCase.handleExistingSubscription`:
- Já existe uma `active` para o **mesmo** plano e ainda dentro do prazo (`expiresAt` no futuro) → rejeita com erro (`Client already has an active subscription to this plan`).
- Já existe uma `active` para **outro** plano e ainda dentro do prazo → a antiga é marcada `canceled` (troca de plano) e sua `ApiKey` é revogada; a nova `Subscription`/`ApiKey` seguem o fluxo normal.
- Já existe uma `active` mas o prazo já passou → a antiga é marcada `expired` (dado que nenhum job periódico faz essa varredura ainda) e sua `ApiKey` é revogada; a nova assinatura é criada normalmente.

### ApiKey

Credencial usada pelos sistemas externos para chamar `POST /validate-permission`.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `subscriptionId` | UUID | FK → `Subscription` |
| `keyHash` | String | hash da chave (via `PasswordEncoder`), nunca a chave em texto puro |
| `plainKey` | String | **transiente** — existe só no instante da criação (retorno ao cliente); não é persistido, não tem coluna na migration |
| `active` | boolean | `false` após revogação |
| `createdAt`, `revokedAt` | timestamp | — |

Criada via Factory Method — ver `docs/PATTERNS.md`.

### PaymentRequest / PaymentResult

Value objects de entrada/saída do port `PaymentGateway` (`billing/domain/dto`). `PaymentRequest` carrega `subscriptionId` + `amount`; `PaymentResult` carrega `approved` + `transactionId`. Existem para que `SubscribeToPlanUseCase` nunca dependa do formato de um gateway específico — ver `docs/PATTERNS.md` (Adapter).

### SubscriptionResult

Value object de saída do `SubscribeToPlanUseCase` (`billing/domain/dto`). Agrupa a `Subscription` já ativada + a `ApiKey` recém-gerada (com `plainKey` em texto puro) — é o único ponto do sistema em que a chave em claro existe fora do `ApiKeyFactory`. O controller/`SubscriptionResponseMapper` extrai o `plainKey` para devolver ao cliente; depois disso só o `keyHash` sobrevive no banco.

---

## `permission`

### PermissionCheckRequest

Value object de entrada da `Chain of Responsibility` (`permission/domain/dto`). Carrega os cinco dados que qualquer sistema externo envia para `POST /validate-permission`: `apiKey` (String), `projectId` (UUID), `role` (String), `httpMethod` (String) e `route` (String).

`projectId` e `httpMethod` entraram na etapa 4: sem o primeiro não há como saber em qual projeto procurar a rota, e sem o segundo não dá para distinguir `GET /users` de `POST /users`, que são rotas diferentes pelo invariante do `Project`. Antes disso o evento de auditoria gravava `httpMethod = null`.

### PermissionCheckResult

Value object de saída da chain (`permission/domain/dto`). Carrega `granted` (boolean) e `reason` (String — motivo da negação, ou `"granted"` quando aprovado). Criado só pelos factory methods `allow()` / `deny(reason)`, nunca pelo construtor do record diretamente. O `deny` recebe um `DenialReason`, enum com os motivos possíveis e o texto de cada um, e não um texto livre: nenhum handler nega com um motivo fora da lista, e o `project not found or inactive` que dois handlers devolvem é o mesmo valor.

**Invariante:** a chain para no primeiro handler que devolver `granted = false` — os handlers seguintes nunca são chamados (ver `docs/PATTERNS.md`, Chain of Responsibility).

**Regras aplicadas hoje:** `ApiKeyValidationHandler` exige que a `ApiKey` exista e esteja `active` (consultando `billing`) e que o projeto seja **do mesmo cliente dono da chave** (consultando `project`); `RoleRouteValidationHandler` exige, consultando `project`, que (1) o projeto exista e esteja ativo, (2) a rota `httpMethod` + `route` exista e esteja ativa nele, (3) o cargo exista e esteja ativo nele e (4) **exista uma concessão ativa daquele cargo naquela rota** (`RoleRoute`). `TokenValidationHandler` continua devolvendo `allow()` sempre: representa um 2º fator do usuário final, que ainda não é modelado. O JWT do painel não é esse fator.

É o item (4) que responde à pergunta de negócio do produto: *o cargo X pode acessar a rota Y no projeto Z?* Sem ele, qualquer cargo alcançaria qualquer rota do projeto.

**Dono da chave × dono do projeto** (A08, bloco 3 da Full Stack). A chave aponta para uma `Subscription`, que tem o `clientId`; o `Project` também tem o seu. O `ApiKeyValidationHandler` pergunta ao `billing` quem é o dono da chave (`FindApiKeyOwnerUseCase`, pela porta `ApiKeyValidator`) e ao `project` se o projeto é dele (`CheckProjectOwnerUseCase`, pela porta `ProjectOwnership`). O projeto de outro cliente nega com o mesmo `reason` de um projeto inexistente (`project not found or inactive`); um motivo próprio confirmaria que o projeto existe. Antes, qualquer chave ativa consultava as permissões de qualquer projeto: a Loja X, com a chave dela, descobria os cargos e as rotas de um projeto da Loja Y testando combinações e lendo o `reason`.

As duas checagens ficam no mesmo handler, e não num handler novo entre os dois, como a proposta original sugeria: os handlers são singletons e não guardam estado entre um elo e outro, então um handler novo teria de procurar a chave de novo, e essa busca é o passo mais lento da chain (ver "Limitações conhecidas" abaixo).

---

## `project`

### Project

Projeto de um cliente. Agrega os cargos (`Role`) e as rotas protegidas (`Route`) que o módulo `permission` consulta ao validar um acesso.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `clientId` | UUID | o `Client` dono, tirado do token na criação; sem FK no banco (migration V5) |
| `name` | String | — |
| `description` | String | — |
| `maxRoles` | Integer | limite de cargos; **`null` = sem limite** |
| `roles` | `List<Role>` | 1-N |
| `routes` | `List<Route>` | 1-N |
| `isActive` | boolean | desativação — o projeto existe, mas não valida permissões |
| `createdAt`, `updatedAt` | timestamp | — |
| `deletedAt` | timestamp | **soft delete** — `null` enquanto o projeto existe |

**Invariante:** um `Project` não pode ter mais que `maxRoles` cargos — aplicado em `Project.addRole()`, lança `PlanLimitExceededException` (409). Quando `maxRoles` é `null`, não há limite.

**Invariante:** dois cargos do mesmo projeto não podem ter o mesmo `name`, comparação **case-insensitive** (`Admin` e `admin` são o mesmo cargo) — aplicado em `Project.addRole()`, lança `RoleAlreadyExistsException` (409).

**Invariante:** duas rotas do mesmo projeto não podem ter a mesma combinação `path` + `httpMethod`, comparação **case-insensitive** e com o `path` normalizado (ver `Route`) — aplicado em `Project.addRoute()`, lança `RouteAlreadyExistsException` (409). A chave é a combinação, não o `path` sozinho: `GET /users` e `POST /users` são rotas distintas e legítimas.

**Buscas no agregado** (achado A27 da Full Stack, bloco 5). Cada regra de busca mora num lugar só, no próprio `Project`: `findRoute(method, path)` acha a rota pela chave da `Route`, `findRoleByName(name)` acha o cargo pelo nome sem diferenciar maiúsculas, e `isDeleted()` diz se o projeto foi excluído. O `addRoute`, o `addRole`, o `CheckRouteAccessUseCase`, o `FindProjectByIdUseCase`, o `CheckProjectOwnerUseCase` e o import de projeto usam esses métodos, em vez de repetir cada um a sua comparação.

**Desativação ≠ exclusão.** São operações independentes, com campos próprios:

| Operação | Campo | Significado |
|---|---|---|
| `deactivate()` | `isActive = false` | projeto existe e é listado, mas está suspenso |
| exclusão (soft delete) | `deletedAt = now()` | projeto deixa de existir para o resto do sistema |

**Invariante:** um projeto excluído (`deletedAt != null`) não aceita **nenhuma** alteração de estado — `addRole()`, `addRoute()`, `activate()`, `deactivate()` e `delete()` lançam `ProjectAlreadyDeletedException` (409). A guarda está centralizada em `Project.ensureNotDeleted()`, chamada como primeira linha de cada mutador. Em particular, `activate()` não ressuscita um projeto excluído.

**Invariante:** `deactivate()` num projeto já inativo lança `ProjectAlreadyInactiveException` (409); `activate()` num projeto já ativo lança `ProjectAlreadyActiveException` (409). São transições de estado inválidas, não erros de programação — por isso herdam `BusinessRuleException` e viram 409, nunca 500.

**Consequência para as consultas:** toda leitura de `Project` filtra `deletedAt IS NULL`. Nas etapas 2-3 isso era um `filter` no stream sobre o `Map`; desde a etapa 4 o filtro desceu para o banco, na consulta derivada `findByClientIdAndDeletedAtIsNullAndNameContainingIgnoreCaseOrderByNameAsc()`. Sem esse filtro, um projeto excluído continua aparecendo no `GET /projects` depois de um `DELETE` bem-sucedido.

**Regra de dono** (bloco 3 da Full Stack). O cliente logado só enxerga os próprios projetos, e o dono é conferido na consulta, e não depois dela: a porta `ProjectRepository` carrega um projeto do painel só pelo `findByIdAndClientId(id, clientId)`, e lista só pelo `searchByName(clientId, name)`. O `FindProjectByIdUseCase` é o funil por onde passam o obter, o alterar e o excluir do projeto, e tudo o que mexe dentro dele: os cargos, as rotas, as concessões e o import de rotas. O purge usa a mesma consulta direto, porque apaga também um projeto já excluído. O projeto de outro cliente lança o mesmo `ProjectNotFoundException` (404) de um id que não existe, para a resposta não revelar que o id existe. O `findById` sem cliente fica só para o `CheckRouteAccessUseCase`, na validação de permissão, que chega com uma `ApiKey`, e não com o token de um cliente; antes dele, o `ApiKeyValidationHandler` já conferiu que o projeto é do dono da chave (`CheckProjectOwnerUseCase`, que usa o `findByIdAndClientId`).

**Exclusão definitiva.** A porta `ProjectRepository` ganhou `deleteById(UUID)` na etapa 4, usado só pelo `PurgeProjectUseCase` (`DELETE /projects/{id}/purge`). O soft delete continua sendo comportamento do agregado (`Project.delete()`); a remoção física é uma operação administrativa separada, que apaga cargos e rotas em cascata. Até a etapa 3 a porta não tinha esse método justamente para impedir que a exclusão lógica fosse contornada — a exceção agora é explícita e tem um único chamador.

### Role

Cargo dentro de um projeto. Referencia o projeto pai por `projectId` (UUID), não por objeto.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `projectId` | UUID | FK → `Project` |
| `name`, `description` | String | — |
| `isActive` | boolean | — |
| `createdAt`, `updatedAt` | timestamp | — |

> `Role` carrega `List<RoleRoute> permissions` — as concessões daquele cargo, incluindo as já revogadas. `activePermissions()` devolve só as vigentes e `hasActiveAccessTo(routeId)` é o que o `CheckRouteAccessUseCase` consulta.

### Route

Rota protegida de um projeto.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `projectId` | UUID | FK → `Project` |
| `name`, `description` | String | — |
| `path` | String | caminho protegido, normalizado: com `/` no começo e sem `/` no fim |
| `httpMethod` | `HttpMethod` | enum de `shared/domain`: `GET`, `POST`, `PUT`, `PATCH` ou `DELETE`. É a única lista dos métodos aceitos: a validação dos requests usa o `HttpMethod.PATTERN`, e o resto do código, o `HttpMethod.parse` |
| `isActive` | boolean | — |
| `createdAt`, `updatedAt` | timestamp | — |

**Criação** (achados A10 e A11 da Full Stack, bloco 5). Toda rota nova nasce pelo `Route.create(name, httpMethod, path, description)`, seja pela API, pelo import de CSV ou pelo import de projeto: espaços nas pontas saem, o método vira `HttpMethod` (em qualquer caixa), o `path` é normalizado (`orders/{id}/` vira `/orders/{id}`) e cada campo precisa caber na coluna (`name` até 80, `path` e `description` até 255). O que quebra uma regra lança `InvalidRouteDataException` (400), com o nome do campo. Antes, só o import de CSV normalizava o `path`, e `/orders/` cadastrado pela API e `orders` vindo do CSV viravam duas rotas.

**Chave e comparação.** `key()` é o que faz uma rota única no projeto: o método e o `path` normalizado, em minúsculas, como o índice único `uq_routes_project_method_path`. `matches(method, path)` compara por ela, então `GET /Orders/` bate com `GET /orders`, também na validação de permissão.

**Importação em lote** (`POST /projects/{projectId}/routes/import`, desde a disciplina de microsserviços). Cada linha do CSV passa pelo `Route.create` e é gravada pelo mesmo `AddRouteToProjectUseCase`. A importação descarta a linha que o agregado recusaria, em vez de deixar o lote falhar: um campo inválido ou longo demais, ou a mesma rota (pela `key()`) já existente no projeto ou repetida no próprio arquivo. Assim uma linha ruim não derruba o lote inteiro.

**Exportação e importação do projeto** (bloco 5 da Full Stack). O export (`GET /projects/{id}/export`) escreve o projeto num JSON sem ids e sem dono, em que cada concessão ativa aponta a rota pela chave. O import (`POST /projects/import`) cria um projeto novo do cliente do token pelo `ImportProjectUseCase`, que monta o agregado pelos mesmos `addRoute`, `addRole` e `grantRouteToRole` das telas, e só grava no fim. Uma regra quebrada pelo arquivo (rota ou cargo repetido, cargos acima do `maxRoles`, concessão para uma rota que não está no arquivo) vira `InvalidProjectFileException` (400): no import o projeto é novo, então o erro é do arquivo, e não um conflito com o que existe. O formato está no `docs/API.md`.

---

### RoleRoute

Entidade associativa entre `Role` e `Route` (`project/domain/roleroute`). É ela que diz **quais rotas cada cargo pode acessar** e, por ter vida própria, também **desde quando** e **até quando**.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `roleId` | UUID | FK → `Role` |
| `routeId` | UUID | FK → `Route` |
| `grantedAt` | timestamp | quando o acesso foi concedido |
| `revokedAt` | timestamp | `null` enquanto a concessão está válida |

**Por que entidade associativa e não uma tabela de junção simples.** Uma tabela `(role_id, route_id)` responde "pode agora?" e nada mais: revogar seria apagar a linha, e a informação de que aquele cargo já teve acesso desapareceria. Com `grantedAt`/`revokedAt`, revogar é **fechar** a linha, não removê-la — e a trilha de auditoria passa a conseguir responder *quando o cargo X deixou de poder acessar a rota Y*, que é exatamente o tipo de pergunta que um sistema de permissões precisa sustentar.

**Invariante:** um cargo tem no máximo **uma** concessão ativa por rota — aplicado em `Project.grantRouteToRole()`, lança `RouteAccessAlreadyGrantedException` (409), e garantido no banco pelo índice único **parcial** `uq_role_routes_active ON role_routes (role_id, route_id) WHERE revoked_at IS NULL`. O "parcial" é o que permite empilhar histórico: conceder → revogar → conceder de novo gera duas linhas para o mesmo par, e só a última fica ativa.

**Invariante:** só se concede o que pertence ao projeto. `Project.grantRouteToRole()` valida que o cargo e a rota são do próprio agregado antes de criar a concessão — `RoleNotFoundException` / `RouteNotFoundException` (404). O `Project` é o agregado raiz justamente porque é o único lugar que enxerga cargos e rotas ao mesmo tempo.

**Invariante:** revogar exige uma concessão ativa. `Project.revokeRouteFromRole()` lança `RouteAccessNotFoundException` (404) se não houver, e `RoleRoute.revoke()` lança `RouteAccessAlreadyRevokedException` (409) se a linha já estiver fechada.

**`isActive()` é derivado**, não armazenado: `revokedAt == null`. Guardar um booleano *e* a data permitiria os dois divergirem; com um campo só, o estado é sempre consistente.

---

## `audit`

Desde 30/09/2026 a trilha mora no `audit-service`, com banco próprio (`audit_db`); o modelo completo, com `ProjectLifecycleEvent` e o mapeamento `SINGLE_TABLE`, está na [documentação dele](https://github.com/Permission-SaaS/permission_saas_audit/blob/main/docs/DOMAIN.md). Aqui ficam só `AuditEvent` e `PermissionCheckEvent`, o evento que o `AuditLogListener` monta e envia, e o modelo de leitura `AuditTrailEntry` (ADR-010).

### AuditEvent (abstrata)

Raiz da trilha de auditoria. É abstrata porque a trilha guarda tipos heterogêneos de evento, cada um com campos próprios — a herança descreve o domínio, não existe só para atender a requisito.

| Campo | Tipo | Observação |
|---|---|---|
| `id` | UUID | PK |
| `projectId` | UUID | FK → `Project`, guardado por id (o módulo `audit` não importa classes de `project`) |
| `occurredAt` | timestamp | default `now()` |

Contrato abstrato: `describe()` (resumo legível, usado no console e no arquivo de auditoria) e `type()` (discriminador — vira a `@DiscriminatorColumn` do mapeamento `SINGLE_TABLE`).

### PermissionCheckEvent

Resultado de uma validação executada pela chain do módulo `permission`. Evento de maior volume da trilha.

| Campo | Tipo | Observação |
|---|---|---|
| `routePath`, `httpMethod`, `roleName` | String | dados da tentativa de acesso |
| `granted` | boolean | resultado |
| `reason` | String | motivo da recusa; `null` quando concedida |
| `durationMs` | double | tempo gasto pela chain |
| `ipAddress`, `country` | String | origem; `country` enriquecido via OpenFeign |

`type()` = `PERMISSION_CHECK`.

### AuditTrailEntry

Modelo de leitura do `permission-service` (`audit/domain`): uma linha da trilha **como o `audit-service` a descreve** — `id`, `type`, `projectId`, `occurredAt` (texto ISO-8601) e `description`. É o que a porta `AuditTrail.search` devolve. Não é um `AuditEvent` porque a resposta do serviço não traz os campos de cada subclasse (`routePath`, `roleName`...), então não dá para reconstruir o evento — e o monolito não precisa: só repassa a consulta.

---

## Limitações conhecidas

Regras que o código aplica hoje de forma incompleta. Foram encontradas em 30/09/2026, ao revisar o
fluxo de `POST /validate-permission`, e ficaram como trabalho futuro: corrigir naquele momento tiraria tempo das
etapas 3 e 4 da disciplina de microsserviços. A outra limitação encontrada ali, a `ApiKey` não ser conferida
contra o dono do projeto, foi resolvida no bloco 3 da Full Stack (A08; ver `PermissionCheckResult`, acima).

### A validação da `ApiKey` fica mais lenta a cada cliente

`FindApiKeyOwnerUseCase` carrega **todas** as chaves ativas (`findAllActive()`) e compara a
chave recebida com cada uma pelo `BCryptPasswordEncoder`. O bcrypt é lento de propósito, então o custo
de cada validação cresce em linha com o número de chaves ativas. No teste manual de 30/09, uma
validação com chave inválida levou 553 ms de `durationMs`. Chave inválida é o pior caso, porque compara
com todas. Isso também abre caminho para abuso: requisições com chaves aleatórias forçam o servidor a
fazer esse trabalho todo.

**Encaminhamento proposto:** guardar a chave com um hash rápido e determinístico (SHA-256) com índice
único e buscar por igualdade, uma consulta só. O bcrypt existe para senhas, que têm pouca entropia e
podem ser adivinhadas; uma `ApiKey` gerada aleatoriamente pela `ApiKeyFactory` não tem esse problema.
Exige uma migration que invalida as chaves atuais, porque o hash bcrypt não converte para SHA-256, então
os clientes precisariam gerar chaves novas.

---

## Planejado (ainda não modelado em código)

- **EndUser** (`project` ou `permission`) — usuário final de um projeto, vinculado a um `Role`.

### `userId` em `PermissionCheckEvent` — saber *quem* tentou, não só com qual cargo

Hoje a trilha registra **o cargo** que tentou o acesso (`roleName`), mas não a pessoa. Duas tentativas
negadas do mesmo cargo são indistinguíveis, e a pergunta mais comum numa investigação — *quem tentou
acessar isso?* — não tem resposta.

**Feature:** acrescentar `userId` ao `PermissionCheckEvent`, preenchido a partir da requisição de
validação.

**Decisões a tomar antes de implementar:**

| Questão | Encaminhamento proposto |
|---|---|
| De quem é esse usuário? | É o **usuário final do sistema cliente**, não o `Client` do nosso `identity`. Quem sabe quem ele é é quem chama a API; portanto o valor vem no corpo de `POST /validate-permission`, não de uma sessão nossa |
| Qual o tipo da coluna? | `VARCHAR`, não `UUID`. Cada cliente identifica seus usuários como quiser — id numérico, e-mail, UUID, login. Um `UUID` obrigaria todos ao nosso formato |
| Tem FK? | Não, pelo mesmo motivo de `projects.client_id` e `audit_events.project_id` (ADR-004): a referência aponta para fora do nosso banco |
| É obrigatório? | Não no primeiro momento. Torná-lo `@NotBlank` quebra todo cliente já integrado; entra opcional e a obrigatoriedade vira uma decisão de versionamento do contrato |
| E o `performedBy` que já existe? | É outro conceito e fica como está: em `ProjectLifecycleEvent` ele identifica o **`Client`** que mexeu no projeto. `userId` é o usuário final de quem sofreu a validação |

**Onde a mudança bate:**

Desde 30/09/2026 a trilha mora no `audit-service` (ADR-010), então a mudança atravessa os dois projetos:

1. **`audit-service`:** migration `V2` — `ALTER TABLE audit_events ADD COLUMN user_id VARCHAR(120)`,
   mais um índice (`user_id`, `occurred_at DESC`), que é como a consulta de investigação vai filtrar.
2. **`audit-service`:** `PermissionCheckEvent.userId`, `describe()` passando a citá-lo,
   `PermissionCheckEventJpaEntity`, o `AuditEventRepositoryAdapter` nos dois sentidos e o
   `RegisterPermissionCheckRequest` do `POST` e o `PermissionCheckPayload` da mensagem da fila.
3. **`permission-service`:** `ValidatePermissionRequest` → `PermissionCheckRequest` →
   `PermissionValidatedEvent` → `AuditLogListener` → `PermissionCheckEvent` → `PermissionCheckPayload`
   da mensagem (`RabbitAuditEventPublisher`). É o mesmo caminho que `projectId` e `httpMethod` percorreram na etapa 4, e serve de
   roteiro.
4. **Os dois:** `GET /audit-events?userId=` — filtro `(:userId IS NULL OR event.userId = :userId)` a
   mais nas consultas JPQL do serviço, e o parâmetro repassado pelo `AuditClient` e pela porta
   `AuditTrail` do monolito.
5. Coleção Postman e `docs/API.md`.

**Ressalva de privacidade:** o campo passa a guardar um identificador de pessoa vindo de outro sistema.
Vale registrar por quanto tempo a trilha é retida e evitar aceitar ali dados que identifiquem além do
necessário — um id opaco basta, e-mail já é dado pessoal.

Ver estrutura completa no `docs/DER.pdf` do repositório guarda-chuva.
