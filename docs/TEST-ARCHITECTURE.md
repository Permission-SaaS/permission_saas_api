# Arquitetura de Testes — Permission SaaS

## Por que testar? A regra de ouro

Testes não são opcionais — eles são a única forma de saber se o código que escrevemos faz o que achamos que faz. Um código sem teste é um código que "parece funcionar hoje". Com o tempo, à medida que o projeto cresce, uma mudança em um lugar quebra outra coisa que ninguém sabia que dependia dali.

O objetivo desta arquitetura é garantir que cada integrante saiba:

- **O que** testar em cada camada
- **Como** escrever o teste (com exemplos prontos para copiar)
- **Onde** colocar o arquivo de teste
- **Quando** rodar os testes

---

## A Pirâmide de Testes

```
          /\
         /  \
        / E2E\         ← smoke test completo (1 por módulo)
       /------\
      /  Slice \       ← testes de controller HTTP (@WebMvcTest)
     /----------\
    / Integration\     ← testes de repositório com banco real
   /--------------\
  /   Unit Tests   \   ← testes de domínio e use case (maioria!)
 /------------------\
```

**Regra prática:** quanto mais baixo na pirâmide, mais testes você escreve. Testes unitários são rápidos e baratos; testes de integração são lentos e custosos — use com moderação e propósito.

| Tipo               | Velocidade    | Spring Context | Banco          | Quantidade      |
| ------------------ | ------------- | -------------- | -------------- | --------------- |
| Unit               | Milissegundos | Não           | Não           | Muitos          |
| Integration (IT)   | Segundos      | Completo       | PostgreSQL (Testcontainers) | Poucos |
| Slice (Controller) | Segundos      | Parcial        | Não           | Um por endpoint |
| Smoke (SpringBoot) | 10–30s       | Completo       | PostgreSQL (Testcontainers) | Um por módulo |

---

## Estrutura de Arquivos de Teste

Os testes espelham exatamente a estrutura do código principal. Para cada arquivo em `src/main/java`, existe um arquivo de teste correspondente em `src/test/java`.

```
src/test/java/com/saas/permissions/
│
├── identity/
│   ├── domain/
│   │   └── ClientTest.java                    ← testa regras do entity
│   ├── application/
│   │   └── RegisterClientUseCaseTest.java     ← testa o use case (unit, com mock)
│   ├── infrastructure/
│   │   └── ClientRepositoryAdapterIT.java     ← testa o repositório (integration)
│   └── api/
│       └── ClientControllerIT.java            ← sem GET /clients: só o cadastro sobrou (existe)
│
├── billing/
│   ├── domain/
│   ├── application/
│   │   └── SubscribeToPlanUseCaseTest.java
│   ├── infrastructure/
│   │   └── FakePaymentGatewayAdapterTest.java
│   └── api/subscription/
│       └── SubscriptionControllerIT.java      ← a assinatura do cliente do token (existe)
│
├── project/
│   ├── domain/
│   │   ├── project/ProjectTest.java           ← as regras do agregado, inclusive as buscas do A27 (existe)
│   │   └── route/RouteTest.java               ← a criação da rota (A10, A11) e a comparação (existe)
│   ├── application/project/
│   │   ├── FakeProjectRepository.java         ← o repositório em memória dos testes do pacote (existe)
│   │   ├── ProjectUseCasesTest.java           ← os casos de uso do projeto e a regra de dono (existe)
│   │   └── PermissionCheckUseCasesTest.java   ← o que o permission pergunta ao project (existe)
│   └── api/project/
│       ├── ProjectControllerIT.java           ← o CRUD por HTTP, com MockMvc e PostgreSQL (existe)
│       └── ProjectFileIT.java                 ← o export e o import do projeto em JSON (existe)
│
├── permission/
│   ├── application/
│   │   └── ValidatePermissionUseCaseTest.java ← a chain inteira, com os handlers reais (existe)
│   └── api/
│       └── PermissionControllerIT.java        ← POST /validate-permission ponta a ponta (existe)
│
├── shared/domain/
│   └── HttpMethodTest.java                    ← o PATTERN dos requests igual aos valores do enum (existe)
│
├── shared/infrastructure/
│   ├── CorsConfigIT.java                      ← o CORS pela cadeia de segurança real (existe)
│   └── CorsPropertiesTest.java                ← a lista de origens nunca vazia nem com * (existe)
│
├── TestcontainersConfiguration.java          ← o PostgreSQL dos testes de integração (existe)
├── SecurityIT.java                            ← a segurança ponta a ponta, com login e token assinado (existe)
└── PermissionSaasApplicationIT.java           ← smoke test geral: o contexto sobe (já existe)
```

**Convenção de nomes (decidida em 30/11/2026): o código de teste é todo em inglês.**

- `*Test.java` → teste unitário ou slice, sem banco de dados.
- `*IT.java` → teste de integração: sobe o Spring e um PostgreSQL do Testcontainers (precisa do Docker).
- O método diz o comportamento com `should...` (`shouldReturn404ForUnknownProject`), e o `@DisplayName` é a
  mesma frase em inglês, em minúsculas: `@DisplayName("should return 404 when the project does not exist")`.
- Comentários (`// ARRANGE`, `// ACT`, `// ASSERT`), dados de teste e mensagens também em inglês. O código não
  mistura duas línguas; só o texto deste documento, como o dos outros docs, fica em português.

---

## Configuração do Ambiente de Testes

### Perfil `test` (src/test/resources/application-test.yml)

Desde 30/11/2026, os testes que sobem o Spring rodam num **PostgreSQL de verdade**, num container do
[Testcontainers](https://java.testcontainers.org/), e não mais no H2. O `application-test.yml` ficou só com o
que é dos testes (o Config Server desligado, o usuário do Swagger, o endereço do `audit-service`); o banco, o
Flyway e o `ddl-auto: validate` seguem o `application.yml`, como em produção.

```java
// src/test/java/com/saas/permissions/TestcontainersConfiguration.java
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:16");
    }
}
```

Cada teste de integração declara `@Import(TestcontainersConfiguration.class)`. O `@ServiceConnection` aponta o
datasource para o container, e o Spring guarda o contexto entre as classes de teste: cada contexto diferente
sobe um container só. Os testes de unidade não sobem o Spring e não precisam do Docker.

> **Por que o H2 saiu.** O H2 imita o PostgreSQL, mas não é ele: com o Flyway desligado, o schema dos testes
> era criado pelo Hibernate a partir das entidades, e não pelas migrations. Na primeira execução no PostgreSQL,
> o caso "preservar a linha revogada e aceitar nova concessão" falhou no índice único **parcial**
> `uq_role_routes_active`, que o H2 nem tinha: revogar e conceder de novo o mesmo par cargo–rota num só
> `save()` inseria a concessão nova antes de gravar a revogação da antiga. O `ProjectRepositoryAdapter` passou
> a gravar as concessões em duas passadas, com um flush no meio. Os testes também passaram a conferir as
> migrations: um SQL que só o PostgreSQL aceita, ou que ele recusa, aparece no teste, e não na produção.

---

## Tipo 1 — Teste Unitário de Use Case

É o tipo mais importante e o que o time deve dominar primeiro.

**Objetivo:** verificar se a **regra de negócio** está correta, sem subir banco, servidor web ou Spring.

**Ferramenta:** JUnit 5 + Mockito (já incluídos via `spring-boot-starter-test`).

**Como funciona o Mockito:** em vez de usar o repositório real (que precisaria de banco), criamos um "dublê" (`mock`) que simula o comportamento. Você define o que o mock deve retornar para cada chamada.

### Exemplo: RegisterClientUseCaseTest

```java
// src/test/java/com/saas/permissions/identity/application/client/RegisterClientUseCaseTest.java
package com.saas.permissions.identity.application.client;

import com.saas.permissions.identity.application.client.command.RegisterClientCommand;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)          // habilita o Mockito sem subir Spring
@DisplayName("RegisterClientUseCase")
class RegisterClientUseCaseTest {

    @Mock
    private ClientRepository clientRepository;   // dublê — não toca o banco

    @Mock
    private PasswordEncoder passwordEncoder;     // dublê — não chama BCrypt de verdade

    @InjectMocks
    private RegisterClientUseCase useCase;       // o que estamos testando

    // ── helpers ──────────────────────────────────────────────────────────────

    private RegisterClientCommand validCommand() {
        return new RegisterClientCommand(
            "Ana Silva", "ana@email.com", "11999990000",
            "senha123", null, null
        );
    }

    // ── testes ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("should register the client when the email is not in use")
    void shouldRegisterClientSuccessfully() {
        // ARRANGE — configure o que os mocks devem retornar
        when(clientRepository.existsByEmail("ana@email.com")).thenReturn(false);
        when(passwordEncoder.encode("senha123")).thenReturn("hash_da_senha");
        when(clientRepository.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

        // ACT — execute o método que queremos testar
        Client result = useCase.execute(validCommand());

        // ASSERT — verifique o resultado
        assertThat(result.getName()).isEqualTo("Ana Silva");
        assertThat(result.getEmail()).isEqualTo("ana@email.com");
        assertThat(result.getPasswordHash()).isEqualTo("hash_da_senha");
        assertThat(result.getProvider()).isEqualTo(AuthProvider.local);
        verify(clientRepository).save(any(Client.class));   // confirma que save() foi chamado
    }

    @Test
    @DisplayName("should throw when the email is already in use")
    void shouldThrowWhenEmailAlreadyExists() {
        // ARRANGE
        when(clientRepository.existsByEmail("ana@email.com")).thenReturn(true);

        // ACT + ASSERT — verifica que a exceção correta é lançada
        assertThatThrownBy(() -> useCase.execute(validCommand()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("ana@email.com");

        verify(clientRepository, never()).save(any());  // garante que save() NÃO foi chamado
    }

    @Test
    @DisplayName("should not encode a password when the provider is OAuth")
    void shouldNotHashPasswordForOAuthProvider() {
        // ARRANGE
        var oauthCommand = new RegisterClientCommand(
            "Ana Silva", "ana@email.com", null,
            null, AuthProvider.google, "google-id-123"
        );
        when(clientRepository.existsByEmail(anyString())).thenReturn(false);
        when(clientRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // ACT
        Client result = useCase.execute(oauthCommand);

        // ASSERT
        assertThat(result.getPasswordHash()).isNull();
        verify(passwordEncoder, never()).encode(any());  // encoder não foi chamado
    }
}
```

### Anatomia de um teste — padrão AAA

Todo teste deve ter exatamente três seções:

```
ARRANGE  → configura o cenário (mocks, dados de entrada)
ACT      → executa a ação que está sendo testada (normalmente 1 linha)
ASSERT   → verifica se o resultado está correto
```

Separe visualmente as seções com comentários `// ARRANGE`, `// ACT`, `// ASSERT`. Isso torna o teste legível para qualquer pessoa do time.

---

## Tipo 2 — Teste Unitário de Domínio

Testa regras que vivem direto nas entidades ou value objects, sem mock algum.

### Exemplo: ClientTest

```java
// src/test/java/com/saas/permissions/identity/domain/client/ClientTest.java
package com.saas.permissions.identity.domain.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

@DisplayName("Client")
class ClientTest {

    @Test
    @DisplayName("should start active and with the email not verified")
    void shouldHaveDefaultValues() {
        Client client = Client.builder()
            .name("João")
            .email("joao@email.com")
            .build();

        assertThat(client.getStatus()).isEqualTo(ClientStatus.active);
        assertThat(client.isEmailVerified()).isFalse();
        assertThat(client.isBlocked()).isFalse();
        assertThat(client.getLoginAttempts()).isZero();
    }
}
```

### Casos que só existem por causa do agregado mutável

`ProjectTest.shouldNotMutateAggregateWhenValidationFails()` é um teste de regressão, não de regra de negócio: ele garante que `Project.update()` roda **todas** as validações antes de qualquer atribuição. Com a persistência JPA o risco não sumiu, mudou de forma: o `ProjectRepositoryAdapter` copia os campos do domínio para uma entidade **gerenciada** pelo `EntityManager`, e o que estiver nela no fim da transação vai para o banco no flush. Uma alteração parcial feita antes da exceção chegaria ao disco na próxima gravação do mesmo agregado.

É a mesma classe de problema descrita no ADR-002 (`@Data` no domínio) — enquanto o agregado for mutável por fora, cada operação que valida vários campos merece um teste de "não alterou nada".

`ProjectUseCasesTest` usa um `FakeProjectRepository` próprio, e não a implementação real: o teste de use case não deve subir contexto Spring nem banco. O fake replica o contrato da porta — inclusive o filtro do dono, o de `deletedAt` e a ordenação que as consultas derivadas fazem no banco —, e é isso que mantém o teste unitário fiel ao comportamento de produção. Quando uma consulta derivada muda, o fake muda junto; o `ProjectRepositoryAdapterIT` é quem prova que a derivada realmente faz o que o fake finge.

---

## Tipo 3 — Teste de Controller (Slice)

Testa se o endpoint HTTP faz a coisa certa: lê o body, converte para command, chama o use case e retorna o status HTTP correto.

**Ferramenta:** `@WebMvcTest` — sobe apenas a camada web (controller, mappers, filtros). O use case é mockado.

### Exemplo: ClientControllerTest

```java
// src/test/java/com/saas/permissions/identity/api/client/ClientControllerTest.java
package com.saas.permissions.identity.api.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saas.permissions.identity.api.client.mapper.ClientResponseMapper;
import com.saas.permissions.identity.api.client.mapper.RegisterClientMapper;
import com.saas.permissions.identity.application.client.RegisterClientUseCase;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ClientController.class)
@DisplayName("ClientController")
class ClientControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private RegisterClientUseCase registerClientUseCase;

    @MockitoBean
    private RegisterClientMapper registerClientMapper;

    @MockitoBean
    private ClientResponseMapper clientResponseMapper;

    @Test
    @DisplayName("POST /clients/register should return 201 with the created client")
    void shouldReturn201WhenClientRegistered() throws Exception {
        // ARRANGE
        var requestBody = """
            {
                "name": "Ana Silva",
                "email": "ana@email.com",
                "rawPassword": "senha123"
            }
            """;

        var savedClient = Client.builder()
            .id(UUID.randomUUID())
            .name("Ana Silva")
            .email("ana@email.com")
            .status(ClientStatus.active)
            .provider(AuthProvider.local)
            .build();

        when(registerClientMapper.map(any())).thenReturn(null);     // mapper é testado à parte
        when(registerClientUseCase.execute(any())).thenReturn(savedClient);
        when(clientResponseMapper.map(any())).thenReturn(
            new com.saas.permissions.identity.api.client.dto.ClientResponse(
                savedClient.getId(), "Ana Silva", "ana@email.com", ClientStatus.active
            )
        );

        // ACT + ASSERT
        mockMvc.perform(post("/clients/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Ana Silva"))
            .andExpect(jsonPath("$.email").value("ana@email.com"));
    }

    @Test
    @DisplayName("POST /clients/register should return 400 when the body is empty")
    void shouldReturn400WhenBodyIsInvalid() throws Exception {
        mockMvc.perform(post("/clients/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest());
    }
}
```

---

## Tipo 4 — Teste de Integração de Repositório

Testa se o adapter JPA está mapeando corretamente os dados para o banco.

**Ferramenta:** `@SpringBootTest` com o `TestcontainersConfiguration`: o adapter grava num PostgreSQL de verdade, com o schema das migrations.

> **Sufixo `IT` e o plugin failsafe.** Classes terminadas em `IT` não são executadas pelo surefire (`./mvnw test`) — quem as roda é o **failsafe**, na fase `verify`. Até a etapa 4 o plugin não estava declarado no `pom.xml`, então `ClientRepositoryAdapterIT` existia mas nunca executava. O failsafe entrou no `pom.xml` junto com o `ProjectRepositoryAdapterIT`; a partir daí `./mvnw verify` é o comando que roda a suíte inteira. O `Dockerfile` roda só o `mvn package`, ou seja, os testes de unidade: por isso todo teste que sobe o Spring e o PostgreSQL termina em `IT` (o smoke test virou `PermissionSaasApplicationIT` em 30/11/2026), já que dentro do build da imagem não há Docker para o Testcontainers. Os de integração rodam no `verify`, na sua máquina e no CI.

**O que o `ProjectRepositoryAdapterIT` cobre** (`project/infrastructure/project`), e por que cada caso existe:

| Caso | O que provaria estar quebrado se falhasse |
|---|---|
| gravar e recarregar o agregado com cargos e rotas | o `@OneToMany`/`@ManyToOne` e o `cascade = ALL` — sem eles os filhos não chegam ao banco |
| adicionar um cargo a um projeto já gravado | o `merge` do adapter: ele muta a coleção gerenciada em vez de substituí-la, que é o que `orphanRemoval = true` exige |
| filtrar por trecho do nome ignorando maiúsculas | a consulta derivada `findByClientIdAndDeletedAtIsNullAndNameContainingIgnoreCaseOrderByNameAsc` |
| buscar só os projetos do cliente | o `clientId` na mesma consulta: sem ele, a lista de um cliente mostraria os projetos de todos |
| achar pelo id só para o dono, mesmo depois do soft delete | o `findByIdAndClientId` da regra de dono, e que ele devolve o excluído, que o purge precisa apagar |
| não devolver projetos excluídos logicamente | que o filtro de `deletedAt` está no banco, e que o soft delete **não** apagou a linha |
| remover em cascata cargos e rotas no `deleteById` | a cascata do `orphanRemoval` + `ON DELETE CASCADE`, usada pelo `PurgeProjectUseCase` |
| gravar e recarregar a concessão de uma rota a um cargo | o `@ManyToOne` duplo da `RoleRouteJpaEntity` e o `save()` em duas etapas do adapter (ADR-007) |
| preservar a linha revogada e aceitar nova concessão | o índice único **parcial** e o fato de revogar fechar a linha em vez de apagá-la — é o histórico que a auditoria consome |
| negar acesso a rota sem concessão | que `Project.allows()` exige `RoleRoute` ativo, e não apenas coexistência de cargo e rota |

> O caso "gravar e recarregar a concessão" foi o que revelou o bug do `save()` em duas etapas: pela API o problema não aparece, porque rota e concessão chegam em requisições separadas e a rota já está no banco. Só um agregado que **nasce** com concessões expõe a rota transiente. É o argumento prático para o teste de integração existir mesmo havendo verificação manual pela coleção Postman.

Os testes geram nomes com `UUID.randomUUID()` porque compartilham o mesmo PostgreSQL dentro da execução — cada caso precisa achar só os seus próprios dados.

```java
// src/test/java/com/saas/permissions/identity/infrastructure/client/ClientRepositoryAdapterIT.java
package com.saas.permissions.identity.infrastructure.client;

import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.*;

@DataJpaTest
@ActiveProfiles("test")
@Import(ClientRepositoryAdapter.class)   // importa apenas o adapter que queremos testar
@DisplayName("ClientRepositoryAdapter (IT)")
class ClientRepositoryAdapterIT {

    @Autowired
    private ClientRepository clientRepository;

    @Test
    @DisplayName("should save a client and find it by email")
    void shouldSaveAndFindByEmail() {
        // ARRANGE
        var client = Client.builder()
            .name("Maria")
            .email("maria@email.com")
            .provider(AuthProvider.local)
            .build();

        // ACT
        clientRepository.save(client);
        var found = clientRepository.findByEmail("maria@email.com");

        // ASSERT
        assertThat(found).isPresent();
        assertThat(found.get().getName()).isEqualTo("Maria");
    }

    @Test
    @DisplayName("existsByEmail should return true when the email is already registered")
    void shouldReturnTrueWhenEmailExists() {
        var client = Client.builder()
            .name("Pedro")
            .email("pedro@email.com")
            .provider(AuthProvider.local)
            .build();
        clientRepository.save(client);

        assertThat(clientRepository.existsByEmail("pedro@email.com")).isTrue();
        assertThat(clientRepository.existsByEmail("outro@email.com")).isFalse();
    }
}
```

---

## A API por HTTP, ponta a ponta — `ProjectControllerIT`

O `ProjectControllerIT` (`project/api/project`) chama o CRUD de `/projects` com o **MockMvc**, sem abrir porta,
e o pedido passa por todas as camadas até o PostgreSQL do Testcontainers. Usa o `MockMvcTester`, a versão do
MockMvc com as asserções do AssertJ (`assertThat(mvc.get().uri("/projects/{id}", id)).hasStatusOk()`). Cada caso
cria os próprios projetos com um nome único, e cada um é um cliente novo: o `jwt()` do `spring-security-test` põe no
contexto um token com o `sub` = um UUID sorteado por teste, que é o cliente que o `@CurrentClientId` entrega ao
controller.

| Grupo | O que cobre |
|---|---|
| `POST /projects` | 201 com o `Location` e o `clientId` do token; 400 para nome em branco, `maxRoles` menor que 1 e JSON malformado |
| `GET /projects` | o projeto pelo id; 404 para id desconhecido; a busca por trecho do nome; excluído não aparece |
| `PUT /projects/{id}` | alterar tudo; manter o que não foi enviado; 400 para nome em branco; 409 quando o limite fica abaixo dos cargos; 404 para desconhecido e para excluído |
| `DELETE /projects/{id}` | 204 e depois 404; 404 na segunda exclusão |
| `DELETE /projects/{id}/purge` | remove de vez; a segunda vez responde 404; remove também o projeto já excluído logicamente |
| regra de dono | o `clientId` vem do token, e o do corpo é ignorado; a lista traz só os projetos do cliente; o projeto de outro cliente responde 404 com o mesmo corpo de um id desconhecido; alterar, excluir e o purge do projeto de outro cliente respondem 404 e não mexem nele; os cargos, as rotas, as concessões e o import de rotas do projeto de outro cliente também respondem 404, e o projeto continua com o mesmo cargo, a mesma rota e a concessão ativa |
| erros do cliente | 400 para id que não é UUID, 405 para método não suportado, 404 para URL inexistente, 415 para `Content-Type` que não é JSON (antes, os quatro respondiam 500) |
| import de rotas (CSV) | o import no próprio projeto; o `path` normalizado, a linha repetida depois de normalizada e a linha com um nome maior que a coluna descartadas, com o job `COMPLETED` (antes do A11, o nome longo derrubava o passo inteiro) |

## O export e o import do projeto — `ProjectFileIT`

O `ProjectFileIT` (`project/api/project`, bloco 5 da Full Stack) usa o mesmo `jwt()` do `ProjectControllerIT`. Um
projeto de exemplo tem duas rotas e dois cargos; o Admin pode chamar as duas, e o Viewer recebeu as duas e depois
teve uma revogada.

| Grupo | O que cobre |
|---|---|
| export | o arquivo com o `Content-Disposition` de anexo e o nome sem acentos; o formato e a versão; as rotas e os cargos em ordem; só as concessões ativas (a revogada do Viewer fica de fora); nenhum id nem `clientId`; 404 para o projeto de outro cliente e para um excluído |
| ida e volta | importar o que foi exportado cria um projeto novo, do cliente do token, e o export dele é o mesmo arquivo, a não ser pelo `exportedAt` |
| dono | um `clientId` no arquivo é ignorado: o projeto é do cliente do token |
| normalização | a rota `orders/` vira `/orders`, e a concessão que aponta `/Orders` a encontra |
| arquivo inválido | 400 para outro `format`, outra `version`, falta do nome e das rotas, nome maior que a coluna e método que não é um dos cinco (a mensagem diz o campo, como `routes[0].name`) |
| regra do projeto | 400 para rota repetida depois de normalizada, cargos acima do `maxRoles` e concessão para uma rota que não está no arquivo; neste último, nem o projeto foi gravado |
| tamanho | 413 para um corpo acima de 1 MB, que nem chega a ser lido (um JSON fora do formato responderia 400 se fosse); 411 sem `Content-Length` |

## A assinatura e os clientes — `SubscriptionControllerIT` e `ClientControllerIT`

O `SubscriptionControllerIT` (`billing/api/subscription`) assina um plano pelo `POST /subscriptions` com o
`jwt()` de um cliente salvo pelo teste, porque o caso de uso confere que o cliente existe. O gateway de
pagamento é o simulado, que sempre aprova.

| Caso | O que cobre |
|---|---|
| cliente do token | 201 com a `ApiKey`; a assinatura ativa é do cliente do token, e não do `clientId` mandado no corpo |
| cliente removido | 404 `Client not found` quando o `sub` do token não é mais um cliente |
| corpo inválido | 400 sem o `planId` |

O `ClientControllerIT` (`identity/api/client`) guarda a decisão do bloco 3: com o `GET /clients` e o
`GET /clients/{id}`, qualquer cliente logado lia o e-mail de todos os outros. O teste cadastra um cliente e,
com o token de outro, recebe 404 nas duas rotas.

## A segurança ponta a ponta — `SecurityIT`

O `jwt()` do `ProjectControllerIT` põe o token direto no contexto de segurança, então a assinatura nunca é
conferida ali. O `SecurityIT` (na raiz, porque atravessa três módulos: o login do `identity`, a cadeia de filtros
do `shared` e a regra de dono do `project`) faz o caminho de verdade: cadastra os clientes por
`POST /clients/register`, entra por `POST /auth/login` e manda o access token no cabeçalho `Authorization`, que o
filtro do resource server confere com o `JwtDecoder` real.

Cada teste mira um projeto do cliente A, que o próprio A lê com o seu token (o controle, no `@BeforeEach`), e
tenta entrar de outro jeito:

| Tentativa | Resposta |
|---|---|
| sem token | 401, `WWW-Authenticate: Bearer` e a mensagem `Authentication required` |
| o token do cliente B com o `sub` trocado pelo id de A, mantendo a assinatura | 401, `error="invalid_token"` no `WWW-Authenticate` e a mensagem `Invalid or expired token` |
| o token legítimo do cliente B | 404, com o mesmo corpo de um id desconhecido |
| o export do projeto de A (bloco 5) | 200 para A; 401 sem token e com o token adulterado; 404 com o token de B |
| o import sem token, com um corpo de 2 MB | 401: a segurança responde antes de o limite de tamanho olhar o arquivo |

O token adulterado é o ataque de quem consegue ler um JWT (o payload é só Base64, não é cifrado) mas não sabe o
segredo. Para conferir que o 401 vem da assinatura, e não de um payload mal montado, o mesmo token forjado foi
reassinado com o segredo dos testes num teste descartável e respondeu 200: sem o segredo, a fraude não passa;
com ele, passa. Por isso o perfil `prod` lê o segredo só da variável `JWT_SECRET`, sem valor padrão; os
segredos de `dev` e de `test` que estão no repositório servem apenas para a máquina local e para os testes.

## O CORS — `CorsConfigIT` e `CorsPropertiesTest`

O `CorsConfigIT` (`shared/infrastructure`) passa pela cadeia de segurança real. O perfil `test` libera só
`http://localhost:5173`, e o MockMvc atende em `localhost:80`: uma requisição com esse `Origin` é entre origens,
como a do Vite em desenvolvimento.

| Caso | O que cobre |
|---|---|
| preflight da origem liberada | 200, com `Access-Control-Allow-Origin` igual à origem e `Access-Control-Allow-Credentials: true`, que o cookie do refresh exige |
| preflight de outra origem | 403, sem `Access-Control-Allow-Origin` |
| cabeçalho fora da lista | 403 para um preflight que pede `X-Api-Key`, mesmo da origem liberada |
| `Location` exposto | a origem liberada lê o `Location` de uma resposta |
| a requisição em si, de outra origem | um `POST /auth/login` mandado direto, como faria um script que ignora o CORS, recebe 403 `Invalid CORS request`, e não o 401 de senha errada: o login nem rodou |

O CORS é aplicado pelo navegador, que lê os cabeçalhos da resposta; o último caso mostra que o Spring também
recusa a requisição de uma origem fora da lista. O `CorsPropertiesTest` cobre as regras que impedem a API de subir
com uma lista que deixaria qualquer página entrar: vazia, ausente ou com `*` (que, com credenciais, mandaria o
cookie para qualquer site).

**Prova de mutação (20/12/2026).** Liberar qualquer origem no `CorsConfig` (`setAllowedOriginPatterns("*")`) fez
falhar os dois casos de outra origem. Tirar a linha `.cors(...)` do `SecurityConfig` **não** fez nenhum falhar: o
Spring Security aplica o CORS sozinho quando existe um único bean `CorsConfigurationSource`. A linha fica por
clareza, e o teste confere o comportamento, e não a linha.

## Tipo 5 — Teste da Chain of Responsibility (módulo permission)

A validação de permissão é o núcleo do produto e ficou sem teste até o bloco 3 da Full Stack (A24): só a
coleção do Postman a exercitava. Ela é coberta em três camadas.

**A chain inteira, sem Spring — `ValidatePermissionUseCaseTest`** (`permission/application`). O teste monta o
`ValidatePermissionUseCase` com os **três handlers reais**, ligados pelo próprio caso de uso, como em produção.
Só as portas para os outros módulos são falsas, e cabem numa lambda, porque cada porta tem um método só: os
donos das chaves e dos projetos são mapas, e a checagem de rota responde o que cada teste define e conta quantas
vezes foi chamada. O `ApplicationEventPublisher` é a lambda `publishedEvents::add`.

Testar a chain inteira, e não cada elo com um mock do próximo, prova o que o padrão promete: a ordem dos elos e a
parada no primeiro que nega. O contador da checagem de rota fica em zero quando a chave é desconhecida ou é de
outro cliente.

| Caso | O que cobre |
|---|---|
| tudo concede | `granted`, e a checagem de rota rodou uma vez |
| chave desconhecida | `invalid or inactive api key`, sem chegar à rota |
| chave de outro cliente (A08) | `project not found or inactive`, sem chegar à rota |
| projeto que não existe | o mesmo motivo do anterior: a resposta não distingue os dois |
| a rota nega | o motivo da checagem de rota volta como veio |
| evento | um `PermissionValidatedEvent` por validação, também na negada |

**O lado do `project` — `PermissionCheckUseCasesTest`** (`project/application/project`). O
`CheckProjectOwnerUseCase` e o `CheckRouteAccessUseCase` sobre o `FakeProjectRepository`, com um projeto que tem
um cargo com concessão numa rota. Cada `RouteAccessResult` tem o seu caso: projeto inexistente, inativo ou
excluído, rota que não existe (também quando só o método muda), rota inativa, cargo que não existe, cargo
inativo, cargo sem concessão e concessão revogada. O dono é confirmado; outro cliente, um projeto inexistente e um
projeto excluído são recusados.

**Ponta a ponta — `PermissionControllerIT`** (`permission/api`). Tudo é criado pela API, como um cliente faria:
o plano, a assinatura, que devolve a chave, e o projeto, com um cargo, uma rota e a concessão. O
`POST /validate-permission` não recebe token. O caso do A08 assina um segundo cliente e usa a chave dele no
projeto do primeiro.

**Os motivos de negativa.** O código de produção e os testes de unidade usam o enum `DenialReason`
(`permission/domain`): o `PermissionCheckResult.deny` só aceita um valor dele, e o
`project not found or inactive` sai de dois handlers com o mesmo texto, senão a resposta voltaria a distinguir o
projeto de outro cliente de um que não existe. O `PermissionControllerIT` compara o texto literal de propósito:
o motivo é contrato público (a tabela do `API.md`), e mudá-lo tem de quebrar um teste.

**Prova de mutação (19/12/2026).** Com a checagem de dono desligada no `ApiKeyValidationHandler`, dois testes de
unidade e o caso do A08 no IT falharam; no IT, a chave do outro cliente recebeu `granted: true`. Com a checagem
de volta, todos passam.

---

## TDD — Como escrever código com testes

TDD (Test-Driven Development) significa **escrever o teste antes do código**. O ciclo tem três fases:

```
RED    → escreva o teste. Rode. Ele vai falhar (o código ainda não existe).
GREEN  → escreva o mínimo de código para o teste passar. Sem exageros.
REFACTOR → limpe o código sem quebrar o teste. Rode novamente para confirmar.
```

### Passo a passo prático para um novo use case

**1. Crie o arquivo de teste primeiro**

```java
// RegisterClientUseCaseTest.java — escreva ANTES de criar o use case
@Test
void shouldRegisterClientSuccessfully() {
    // ARRANGE
    when(clientRepository.existsByEmail(anyString())).thenReturn(false);
    when(clientRepository.save(any())).thenAnswer(i -> i.getArgument(0));

    // ACT
    Client result = useCase.execute(validCommand()); // isso NÃO compila ainda — tudo bem!

    // ASSERT
    assertThat(result.getName()).isEqualTo("Ana Silva");
}
```

**2. Rode o teste** — ele vai falhar com erro de compilação ou `NullPointerException`. Isso é esperado (fase RED).

**3. Implemente o mínimo** — crie o use case com apenas o suficiente para o teste passar.

**4. Rode novamente** — agora ele deve passar (fase GREEN).

**5. Refatore** — renomeie variáveis, extraia métodos, melhore a legibilidade sem alterar o comportamento.

**6. Volte ao passo 1** para o próximo cenário.

---

## Comandos para rodar os testes

Os comandos rodam dentro da pasta do projeto (`cd permission-service` para a aplicação principal).

```bash
# Rodar todos os testes
./mvnw test

# Rodar apenas uma classe de teste
./mvnw test -Dtest=RegisterClientUseCaseTest

# Rodar apenas um método específico
./mvnw test -Dtest=RegisterClientUseCaseTest#shouldRegisterClientSuccessfully

# Rodar tudo, incluindo os testes de integração (sufixo IT, plugin failsafe). Precisa do Docker.
./mvnw verify

# Rodar só uma classe de integração (os de unidade rodam junto)
./mvnw verify -Dit.test=ProjectControllerIT

# Rodar os testes com relatório detalhado
./mvnw test -Dsurefire.useFile=false

# Ver o relatório HTML após rodar
open target/surefire-reports/*.html
```

---

## O que NÃO testar

Evite testar coisas que o framework já garante:

| Não teste                            | Por quê                                    |
| ------------------------------------- | ------------------------------------------- |
| Getters e setters do Lombok           | O Lombok é testado pelos próprios autores |
| `@NotBlank` sozinho                 | Spring Validation tem testes próprios      |
| Conversão de enum para String no JPA | JPA garante isso                            |
| SQL gerado pelo JPA                   | Faz parte do framework                      |

Teste apenas o comportamento **da sua regra de negócio**.

---

## Guia rápido de decisão

```
Estou testando uma regra de negócio (if, throw, cálculo)?
  └── Use case ou domain → Teste Unitário com Mockito

Estou testando um endpoint HTTP (status code, body JSON)?
  └── Controller → @WebMvcTest

Estou testando se os dados são salvos/buscados corretamente no banco?
  └── Repositório → @DataJpaTest

Quero garantir que o contexto do Spring sobe sem erros?
  └── @SpringBootTest no PermissionSaasApplicationIT
```

---

## Checklist por Pull Request

Antes de abrir um PR, verifique:

- [ ] Todo use case novo tem ao menos 3 cenários testados: sucesso, erro de validação, estado inválido
- [ ] Todo endpoint novo tem teste de slice com pelo menos 2xx e 4xx
- [ ] Nenhum teste usa o banco local: os de unidade não usam banco, e os de integração usam o PostgreSQL do Testcontainers
- [ ] `./mvnw verify` passa localmente (com o Docker rodando) e no CI
- [ ] O teste é todo em inglês, e o nome descreve o comportamento (`should...`), não "testMethod1"

---

## Referências rápidas

| O que usar                              | Para quê                              |
| --------------------------------------- | -------------------------------------- |
| `@ExtendWith(MockitoExtension.class)` | Testes unitários sem Spring           |
| `@Mock`                               | Cria um dublê do tipo anotado         |
| `@InjectMocks`                        | Injeta os mocks na classe testada      |
| `when(...).thenReturn(...)`           | Define o retorno de um mock            |
| `verify(mock).method(...)`            | Verifica se um método foi chamado     |
| `assertThat(x).isEqualTo(y)`          | Asserção principal (AssertJ)         |
| `assertThatThrownBy(...)`             | Verifica que uma exceção é lançada |
| `@WebMvcTest(Controller.class)`       | Slice test de controller               |
| `@DataJpaTest`                        | Slice test de repositório JPA         |
| `@MockitoBean`                        | Mock de bean dentro do contexto Spring |
| `@ActiveProfiles("test")`             | Ativa application-test.yml             |
