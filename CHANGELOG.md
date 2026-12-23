# Changelog

Todas as mudanças relevantes desta aplicação ficam registradas aqui.

O formato segue o [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e as versões seguem o
[Versionamento Semântico](https://semver.org/lang/pt-BR/). Enquanto a versão for `0.x`, o contrato da API ainda
pode mudar entre versões minor.

## [0.1.0] - 2026-12-23

Primeira versão numerada. Corresponde ao estado entregue na disciplina de Full Stack (tag
[`fullstack-entrega`](https://github.com/Permission-SaaS/permission_saas/tree/fullstack-entrega) do
repositório guarda-chuva). As entregas anteriores continuam nas tags `etapa-*`, `arq-etapa-*` e `react-entrega`
do guarda-chuva.

### Added

- **`identity`:** cadastro de cliente (`POST /clients/register`) com API Key; sessão do painel com JWT: login,
  refresh com rotação do token em cookie `HttpOnly`, logout e `GET /auth/me`.
- **`billing`:** planos (`/plans`) e assinatura de plano (`POST /subscriptions`).
- **`project`:** CRUD de projetos com cargos e rotas, vínculo entre cargo e rota, exportação e importação do
  projeto em JSON e importação de rotas em lote por CSV (Spring Batch).
- **`permission`:** validação de permissão `POST /validate-permission`, autenticada pela API Key.
- **`audit`:** cada validação é publicada na fila `audit.events` (RabbitMQ) para o `audit-service`;
  `GET /audit-events` repassa a consulta ao serviço pelo cliente OpenFeign.
- Dois esquemas de autenticação: JWT no painel e `ApiKey` na validação de permissão (ADR-018).
- Formato padrão de erro, Swagger, schema versionado pelo Flyway (`V1` a `V13`) e configuração pelo Config Server.

### Known issues

- `GET /audit-events` exige o token, mas ainda não filtra pelo dono: qualquer cliente logado lê a trilha de
  todos os projetos (A35, ver `docs/API.md`).

[0.1.0]: https://github.com/Permission-SaaS/permission_saas_api/releases/tag/v0.1.0
