# correai-api

API REST para um aplicativo de corrida/caminhada (CorreAI). O usuário registra suas atividades (corrida ou caminhada) e a API calcula estatísticas de desempenho, como distância percorrida na semana/mês, sequência de dias treinados (streak) e maior distância já percorrida.

Este é um **MVP inicial** do projeto.

O andamento detalhado esta em
[`docs/STATUS_DO_PROJETO.md`](docs/STATUS_DO_PROJETO.md). A decisao de arquitetura
esta registrada em
[`docs/adr/0001-arquitetura-hexagonal-e-java-25.md`](docs/adr/0001-arquitetura-hexagonal-e-java-25.md).

## Visão Geral

A aplicação permite que um usuário (anônimo ou cadastrado com e-mail e senha):

- Registre atividades de corrida (`RUN`) ou caminhada (`WALK`), informando distância, duração, tipo de treino, esforço percebido e notas.
- Liste o histórico de atividades registradas.
- Consulte um resumo estatístico (`/stats/summary`) com:
  - Quilometragem da semana atual (`kmWeek`)
  - Quilometragem do mês atual (`kmMonth`)
  - Quantidade de atividades na semana (`activitiesWeek`)
  - Sequência de dias consecutivos com atividade (`streak`)
  - Maior distância já percorrida (`longestDistance`)

O cliente pode chamar `POST /auth/anonymous` (usuário anônimo), `POST /users` (cadastro com nome, e-mail e senha) ou `POST /auth/login` (usuário já cadastrado). Todos devolvem um **JWT** assinado (HS256). Esse token deve ser enviado em todas as chamadas seguintes no header `Authorization: Bearer <token>`.

## Stack Tecnológica

- **Java 25 LTS**
- **Spring Boot 4.1.1** (Spring Framework 7, Jakarta EE 11, Hibernate 7, Tomcat 11, Jackson 3)
  - Spring Web MVC (`spring-boot-starter-webmvc`, REST controllers)
  - Spring Data JPA (persistência)
  - Spring Validation (Bean Validation / `jakarta.validation`)
  - Spring Boot Actuator (health checks / observabilidade)
- **PostgreSQL 16** (banco de dados principal)
- **H2 Database** (em memória, usado apenas nos testes)
- **Spring Security não é usado**: a autenticação é um interceptor com JWT (Nimbus JOSE + JWT)
- **springdoc-openapi** (Swagger UI e OpenAPI 3)
- **Flyway** (migrações de banco)
- **Lombok** (redução de boilerplate em DTOs e entidades JPA; o domínio não usa Lombok)
- **Maven** (build e gerenciamento de dependências)
- **Docker / Docker Compose** (containerização da API e do banco)
- **JUnit 5 + Mockito** (testes unitários), **Testcontainers** e **ArchUnit** e `spring-boot-starter-webmvc-test` (`@WebMvcTest`)

## Arquitetura

O projeto segue arquitetura hexagonal dentro do pacote `com.correai.api`:

```
com.correai.api
├── domain/
│   ├── model/      # Records de domínio (User, Activity), paginação (PageQuery/PageResult) e regras de negócio
│   └── port/
│       ├── in/     # Casos de uso, organizados por feature (activity, stats, user)
│       └── out/    # Portas de persistência, organizadas por feature (activity, user)
├── application/    # Implementação e orquestração dos casos de uso (sem anotações Spring)
├── config/         # BeanConfig: registra os services de aplicação como beans
└── adapter/
  ├── in/web/     # Controllers, configuração web, DTOs REST e PageResponse
  └── out/persistence/ # Entidades JPA, mapeadores e adapters de repositório
```

As dependencias apontam para o dominio: adapters de entrada chamam portas de
entrada, servicos de aplicacao usam portas de saida e os adapters de persistencia
implementam essas portas. O dominio nao conhece Spring, HTTP ou JPA.

- Os modelos `User` e `Activity` são `record`s imutáveis, acessados por `id()`, `distanceKm()` etc. (sem getters `getX()`).
- Os services de `application` não usam `@Service`; são instanciados em `config/BeanConfig`.

### Fluxo de identificação do usuário

`POST /auth/anonymous` cria um `User` anônimo e devolve `{accessToken, tokenType, userId, expiresAt}`. `POST /users` cadastra usuário com e-mail (único, normalizado em minúsculas) e senha (8–72 caracteres, armazenada como hash BCrypt) e `POST /auth/login` autentica por e-mail e senha (`401` para credenciais inválidas; `409` em `POST /users` se o e-mail já existir). O token é emitido e verificado pelo adapter `JwtTokenAdapter` (porta `TokenPort`, biblioteca Nimbus JOSE + JWT). Todas as respostas de sessão incluem também um `refreshToken` de uso único (30 dias, guardado só como hash SHA-256 na tabela `one_time_tokens`); `POST /auth/refresh` o rotaciona. A recuperação de senha usa token de 1 hora; ao confirmar, todos os refresh tokens do usuário são revogados. O login executa uma comparação BCrypt mesmo para e-mails inexistentes, reduzindo a enumeração de contas por tempo de resposta. O envio de e-mail do reset ainda não existe: em dev, defina `app.security.password-reset.log-token=true` para ver o token no log. Limitações conhecidas estão em `docs/STATUS_DO_PROJETO.md`.

Um `HandlerInterceptor` (`UserContextInterceptor`) intercepta as requisições para
`/activities/**`, `/stats/**`, `/goals/**`, `/achievements/**`, `/groups/**`,
`/friendships/**`, `/admin/**`, `/badge-templates/**`, `/challenge-drafts/**`, `/coach/**` e `/users/me/**`:

1. Exige o header `Authorization: Bearer <token>`.
2. Valida assinatura e expiração do token e confirma que o usuário ainda existe.
3. Propaga o `userId` como atributo da requisição (`@RequestAttribute("userId")` nos controllers).

Token ausente, inválido ou expirado resulta em `401`. O segredo é configurado em `app.security.jwt.secret` (mínimo de 32 bytes; em `prod`, variável `JWT_SECRET`) e a validade em `app.security.jwt.expiration` (padrão 30 dias).

### Tratamento de erros

Os erros seguem o formato RFC 7807 (`ProblemDetail`, `application/problem+json`): `400` para parâmetros e payloads inválidos (com o mapa `errors` por campo na validação do body), `401` para autenticação, `503` quando o coach de IA está indisponível e `500` para falhas inesperadas.

### Regras de negócio principais

- `Activity` calcula automaticamente o **pace médio** (`avgPaceSeconds`) a partir da distância e duração informadas.
- Distância e duração devem ser maiores que zero (validado tanto via Bean Validation no DTO quanto na entidade de domínio).
- `StatsApplicationService` calcula:
  - Soma de distâncias da semana (segunda-feira até hoje) e do mês (dia 1 até hoje).
  - Streak: dias consecutivos, a partir de hoje, com pelo menos uma atividade registrada.
  - Maior distância entre todas as atividades do usuário.

### Endpoints

| Método | Rota                | Descrição                                   |
|--------|---------------------|----------------------------------------------|
| POST   | `/auth/anonymous`   | Cria um usuário anônimo e retorna o JWT      |
| POST   | `/auth/login`       | Autentica com `email` e `password` e retorna o JWT |
| POST   | `/auth/refresh`     | Troca o `refreshToken` (uso único) por novo JWT e novo refresh token |
| POST   | `/auth/password-reset/request` | Solicita recuperação de senha (`{"email"}`); sempre `202` |
| POST   | `/auth/password-reset/confirm` | Define nova senha (`{"token","newPassword"}`); `204` |
| POST   | `/users`            | Cadastra usuário (`{"name","email","password"}`) e retorna o JWT |
| GET    | `/users/me`         | Retorna o usuário autenticado (`id`, `name`, `email`, `anonymous`, `createdAt`) |
| PUT    | `/users/me`         | Altera nome e e-mail do usuário autenticado |
| PUT/GET | `/users/me/photo`  | Inclui, substitui ou consulta a foto de perfil |
| POST   | `/users/me/account` | Converte o usuário anônimo/legado em conta (`{"name","email","password"}`); `409` se já tiver conta |
| GET    | `/activities`       | Lista paginada das atividades (`?page=0&size=20`, máx. 100) |
| POST   | `/activities`       | Cria uma nova atividade                      |
| GET    | `/stats/summary`    | Retorna o resumo estatístico do usuário      |
| GET    | `/stats/evolution`  | Evolução semanal (`?weeks=8`, de 1 a 52)     |
| GET    | `/stats/records`    | Três melhores tempos por trecho GPS: 5 km, 10 km, 21,0975 km e 42,195 km |
| GET    | `/activities/{id}`  | Detalhe de uma atividade (inclui tipo de treino, esforço e notas) |
| PUT    | `/activities/{id}`  | Edita tipo, distância, duração, treino, esforço e notas; retorna o detalhe atualizado |
| DELETE | `/activities/{id}`  | Remove uma atividade (404 se não for do usuário) |
| PUT/GET | `/activities/{id}/photo` | Inclui, substitui ou consulta a foto da atividade |
| GET | `/activities/{id}/photos` | Lista os UUIDs das fotos da atividade, incluindo a foto legada |
| PUT/GET | `/activities/{id}/photos/{photoId}` | Envia ou consulta uma foto individual; repetir o PUT com o mesmo UUID substitui apenas essa foto |
| DELETE | `/activities/{id}/photos/{photoId}` | Apaga uma foto da atividade do proprietário; `204` também se já tiver sido apagada |
| PUT/GET | `/activities/{id}/route` | Inclui, substitui ou consulta o percurso em GPX |
| POST   | `/goals`            | Cria um desafio (substitui somente os não conquistados do mesmo tipo e período) |
| GET    | `/goals`            | Lista desafios ativos e conquistas; progresso conquistado é preservado |
| GET    | `/goals/badges`     | Lista conquistas permanentes do usuário |
| DELETE | `/goals/{id}`       | Desativa desafio não concluído; após conclusão retorna `409` |
| POST   | `/coach/ask`        | Pergunta ao coach de IA (`{"question", "history"?}`; pergunta até 500 caracteres, até 10 mensagens anteriores); pode sugerir um desafio, sem criá-lo |
| GET    | `/achievements/me`  | Catálogo completo de badges de conquistas, com estado desbloqueado/bloqueado |
| POST   | `/groups`           | Cria grupo aberto e adiciona seu criador |
| GET    | `/groups?name=...`  | Pesquisa grupos pelo nome, com paginação |
| PUT    | `/groups/{id}/membership` | Adere imediatamente ao grupo |
| DELETE | `/groups/{id}/membership` | Sai do grupo |
| GET    | `/friendships` | Lista amigos e solicitações paginados |
| PUT    | `/friendships/{userId}/request` | Solicita amizade |
| PUT    | `/friendships/{userId}/accept` | Aceita solicitação recebida |
| DELETE | `/friendships/{userId}` | Remove amizade ou cancela solicitação |
| GET    | `/friendships/blocks` | Lista usuários bloqueados pelo usuário |
| PUT    | `/friendships/{userId}/block` | Bloqueia usuário e remove amizade ou solicitação |
| DELETE | `/friendships/{userId}/block` | Desbloqueia usuário |
| GET    | `/admin/role` | Consulta o papel do próprio usuário (`USER` ou `ADMIN`) |
| POST   | `/admin/bootstrap` | Inicializa o primeiro administrador, mediante segredo |
| PUT    | `/admin/users/{userId}` | Administrador concede acesso a uma conta cadastrada |
| DELETE | `/admin/users/{userId}` | Administrador revoga acesso administrativo |
| POST   | `/badge-templates` | Administrador cria um modelo de badge |
| GET    | `/badge-templates` | Lista modelos de badge com paginação |
| GET    | `/badge-templates/{id}` | Consulta um modelo de badge |
| GET    | `/badge-templates/{id}/image` | Imagem SVG do modelo |
| POST   | `/challenge-drafts` | Cria rascunho privado de desafio compartilhado |
| GET    | `/challenge-drafts` | Lista rascunhos próprios, com paginação |
| GET    | `/challenge-drafts/{id}` | Consulta rascunho próprio |
| PUT    | `/challenge-drafts/{id}` | Edita rascunho próprio |
| POST   | `/challenge-drafts/{id}/publish` | Publica o rascunho, tornando-o imutável |
| GET    | `/challenges` | Lista desafios publicados visíveis, com paginação |
| GET    | `/challenges/{id}` | Consulta desafio visível e participação própria |
| PUT    | `/challenges/{id}/participation` | Adere ao desafio visível de forma idempotente |
| GET    | `/challenge-badges/me` | Lista badges conquistadas em desafios, com paginação |
| GET    | `/actuator/health`  | Health check da aplicação                    |
| GET    | `/swagger-ui.html`  | Documentação interativa (OpenAPI em `/v3/api-docs`) |

As rotas `/activities` e `/stats` exigem o header `Authorization: Bearer <token>`.

**Perfil e arquivos:** os endpoints acima exigem autenticação e restringem arquivos ao
usuário proprietário. `PUT /users/me` recebe `name`, `email` e `currentPassword`.
Para contas cadastradas, o e-mail é obrigatório e a senha atual é exigida somente
quando ele muda; e-mail já usado retorna `409`, senha incorreta retorna `401`.
Usuários anônimos podem alterar o nome com `email: null`; para definir e-mail e
senha, usam `POST /users/me/account`.

`PUT /activities/{id}` exige `type`, `distanceKm` (mínimo 0,01 km) e `durationSeconds`
(inteiro positivo). `trainingType`, `perceivedEffort` e `notes` são substituídos:
omitir ou enviar `null` remove o valor; notas têm no máximo 255 caracteres.
A edição preserva identificador, proprietário, data/hora de início, fotos e percurso.
O pace é recalculado, mas o percurso GPS não é alterado. Só o proprietário pode editar;
atividade ausente ou de outro usuário retorna `404`. O último salvamento prevalece.
Fotos são adicionadas e apagadas pelos endpoints de mídia, separadamente da edição dos dados.
O UUID da atividade identifica sua foto legada na galeria; a remoção dessa foto também remove
o arquivo consultado pelo endpoint antigo `/activities/{id}/photo`. Apagar uma foto não altera o percurso.

Os `PUT` de foto e percurso recebem `multipart/form-data` com um campo de arquivo
chamado `file` e substituem o arquivo anterior. Fotos aceitam JPEG ou PNG até
15 MiB, com até 40 milhões de pixels e dimensões máximas de 10.000 pixels por
lado. O aplicativo deve converter fotos HEIC para JPEG ou PNG. A imagem original
é armazenada, inclusive eventuais metadados; o aplicativo deve removê-los antes
do envio se não forem desejados.

O percurso é um arquivo GPX 1.0 ou 1.1 de até 5 MiB, com 2 a 100.000 pontos
de trajeto (`trkpt`) ou rota (`rtept`) e coordenadas válidas. A API valida a
estrutura necessária para os pontos, não o esquema GPX completo, e devolve o
arquivo original em `GET /activities/{id}/route`; o aplicativo é responsável
por interpretá-lo e desenhá-lo no mapa. Os arquivos são armazenados no
PostgreSQL e retornados sem cache; ausentes ou pertencentes a outra pessoa
retornam `404`. Ao excluir uma atividade, seus arquivos são excluídos.

### Administração

Novas contas e usuários anônimos são `USER`; o cadastro público não concede privilégios.
Para inicializar o primeiro `ADMIN`, crie e autentique uma conta com e-mail e senha, configure
`ADMIN_BOOTSTRAP_SECRET` no servidor com um segredo aleatório de pelo menos 32 bytes e envie
`POST /admin/bootstrap` com o JWT dessa conta e o segredo no header `X-Admin-Bootstrap-Secret`.
Sem segredo configurado ou com menos de 32 bytes, a operação fica desabilitada. O bootstrap
só funciona uma vez por banco, inclusive sob requisições concorrentes. Após sua conclusão,
remova o segredo da configuração e reinicie a aplicação de forma controlada.

Um administrador pode conceder ou revogar o papel de outras contas cadastradas pelas rotas
`/admin/users/{userId}`. Contas anônimas não podem ser administradoras; a revogação do último
administrador retorna `409`. As alterações são verificadas no banco a cada operação, mesmo
para JWTs antigos. Ações bem-sucedidas de bootstrap, concessão e revogação são registradas
em `admin_audit`, sem segredos; a proteção contra tentativas abusivas ainda não está
implementada. Use HTTPS e não armazene o segredo na coleção Postman nem em logs. No Docker
Compose, a variável é repassada ao contêiner; defina-a no ambiente sem versioná-la.

### Modelos de badges

Administradores criam modelos imutáveis com nome, descrição, ícone e cor RGB hexadecimal:

```json
{"name":"Caminhante","description":"Uma conquista de caminhada","icon":"FOOTPRINT","color":"#059669"}
```

Os ícones disponíveis são `FOOTPRINT` e `FIVE_K`. A API gera o SVG com moldura fixa inspirada
nos assets existentes; não aceita upload de SVG nem inclui texto informado pelo usuário na
imagem. O SVG é servido com `nosniff` e política de conteúdo restritiva. Usuários autenticados
podem listar e consultar os modelos criados por administradores; o catálogo começa vazio.
Os modelos ainda não estão vinculados aos desafios e o app ainda não os consome.
As 19 badges fixas de `/achievements/me` não são alteradas.

### Rascunhos de desafios compartilhados

O criador pode salvar e revisar um rascunho privado:

```json
{"name":"50 km","description":"Caminhar 50 km","audience":"FRIENDS","metric":"DISTANCE_KM",
 "target":50,"startDate":"2026-06-01","endDate":"2026-06-30","timeZone":"America/Sao_Paulo",
 "badgeTemplateId":"00000000-0000-4000-8000-000000000001"}
```

Substitua as datas do exemplo por um período ainda aberto.

`audience` aceita `FRIENDS`, `GROUP` ou `GLOBAL`; grupo exige `groupId` e participação do
criador, e público global exige administrador. A badge deve ser um modelo existente.
`metric` aceita `DISTANCE_KM` ou `ACTIVITIES`; o alvo deve ser positivo e, para atividades,
inteiro. Datas incluem o dia final no fuso IANA indicado. Consulte apenas seus próprios
rascunhos; os de outro usuário retornam `404`. Edições simultâneas que partem do mesmo
estado são protegidas contra sobrescrita: uma delas retorna `409` se o rascunho mudar
durante o processamento. Essa proteção não detecta formulários desatualizados entre
requisições separadas; consulte o rascunho novamente antes de editá-lo.

Após conferir o rascunho, publique-o com `POST /challenge-drafts/{id}/publish`. É necessário
que o criador ainda seja administrador para publicar globalmente ou membro do grupo para
publicar nele. A publicação é definitiva: um desafio publicado não pode ser editado nem
publicado novamente. Um desafio encerrado não pode ser publicado.

`GET /challenges` lista desafios publicados: globais, de amizades aceitas e de grupos dos
quais o usuário participa, além dos próprios. Bloqueio em qualquer direção oculta os desafios
do outro usuário. `GET /challenges/{id}` retorna `{ "challenge": ..., "participation": ... }`;
`participation` é `null` antes da adesão. Detalhes de desafios invisíveis retornam `404`.

Para participar, chame `PUT /challenges/{id}/participation` entre o início e o fim do período,
no fuso do desafio. A repetição da adesão é idempotente. Atividades realizadas e cadastradas
no período contam desde o início, inclusive as anteriores à adesão. Atividades futuras
passam a contar quando seu horário chega; atividades cadastradas após o encerramento não
contam, assim como as cadastradas antes do início. Registros legados sem data de cadastro são excluídos, pois não é possível verificar
quando foram registrados. Criação, edição e exclusão de atividades atualizam o progresso
transacionalmente; uma mutação cuja avaliação terminar após o fim do período não altera
o resultado final.

Ao atingir o alvo, a badge é permanente e permanece em `GET /challenge-badges/me`, mesmo
que a amizade termine, haja bloqueio ou o usuário saia do grupo. Nessas situações, o acesso
ao desafio e ao progresso é perdido; a participação não é cancelada automaticamente.
Enquanto a participação existir, atividades elegíveis continuam contando mesmo sem acesso
ao desafio, e a badge poderá ser conquistada.
O resultado também é atualizado na consulta e antes de mudanças de atividade, sem depender
de um agendador. `achievedAt` indica quando a conquista foi reconhecida pela API: pode ser
posterior ao encerramento se só então a participação for avaliada. As metas pessoais em
`/goals` e as badges fixas em `/achievements/me` continuam independentes.
O cálculo percorre o histórico de atividades para cada participação pendente; avalie o custo
com volumes reais antes de operar em escala.

### Grupos

Grupos são abertos a usuários autenticados, inclusive anônimos. Envie `{"name":"Corredores"}` para
criar um grupo; o nome tem no máximo 100 caracteres. A busca exige `name` não vazio e aceita
`page` e `size` (padrão 0 e 20, máximo 100). A resposta inclui `member`, indicando se o
usuário autenticado participa. Entrar e sair são idempotentes (`204`); grupo inexistente
retorna `404`. O criador também pode sair, sem excluir o grupo. Desafios de grupo e
administração de grupos ainda não estão implementados.

### Amizades

Qualquer usuário autenticado, inclusive anônimo, pode solicitar amizade pelo UUID do outro
usuário. O UUID próprio aparece em `GET /users/me`; não existe busca de usuários nesta versão.
Somente quem recebeu a solicitação pode aceitá-la. `GET /friendships` retorna entradas com
`userId`, `state` (`PENDING` ou `ACCEPTED`), `incoming` e `createdAt`, com `page` e `size`.
Solicitações repetidas do mesmo remetente são idempotentes; uma solicitação cruzada retorna
`409` e precisa ser aceita explicitamente. Remover também cancela solicitações.

Bloquear remove a relação, impede novas solicitações e aceites em ambos os sentidos e não
revela o bloqueio à outra pessoa: a interação retorna `404`, como para usuário inexistente.
Cada usuário controla apenas seus próprios bloqueios. Desbloquear não restaura a amizade;
se o outro usuário também bloqueou, esse bloqueio continua válido. Bloquear, desbloquear e
remover são idempotentes para usuários existentes. Não é permitido interagir consigo mesmo.
Desafios entre amigos e integração mobile ainda estão pendentes.

### Desafios, conquistas e recordes pessoais

Regras confirmadas pelo usuário em 2026-11-27: conclusões permanecem após editar/apagar
atividades; desafios concluídos não podem ser apagados; ouro, prata e bronze representam
os três melhores tempos pessoais por trecho GPS, independentemente de `RUN` ou `WALK`.
O nome visual é **Desafios**, mantendo as rotas `/goals`.
Para desafios de pace, a comparação usa duração/distância sem arredondamento;
o formato `mm:ss` é somente apresentação.

Ao atingir o objetivo semanal/mensal, o desafio guarda `achievedAt` (UTC), o início do
período e o progresso que gerou a conquista (migração `V9`). Essa fotografia não muda
nas semanas seguintes nem com remoções/edições. A avaliação acontece ao criar/listar
desafios e ao criar/editar/apagar atividades, antes de reduzir o progresso.
`newBadges` na resposta de criação da atividade contém os UUIDs dos desafios conquistados.
Criar um novo desafio do mesmo tipo/período preserva os conquistados e substitui apenas
os ainda não conquistados. Não há imagem PNG para a conclusão de metas.
As mudanças de atividade e suas conquistas são transacionais nos endpoints REST;
falha ao persistir o badge não deixa uma atividade criada com resposta de erro.
Desafios existentes são avaliados no período atual; não há reconstrução de conquistas
históricas que nunca foram registradas.

`GET /stats/records` retorna quatro grupos na ordem das distâncias oficiais, cada um
com até três `efforts` (`activityId`, `durationSeconds` decimal), do menor tempo ao maior.
Grupos sem resultado têm `efforts: []`. Cada atividade fornece somente seu melhor trecho
por distância, evitando medalhas ocupadas por trechos sobrepostos da mesma gravação.
Empates no tempo exato usam o UUID da atividade para ordenação estável.

Os pontos GPX precisam ter `<time>` ISO 8601 com offset ou `Z`, não decrescente
dentro de cada segmento (instantes iguais entre pontos consecutivos são aceitos, um
artefato comum de exportações GPS reais). Os horários são interpretados como instantes, independentemente
do fuso do servidor. A distância usa Haversine (raio 6.371.000 m), com interpolação linear
do tempo entre pontos nas duas extremidades do trecho. Não há tolerância de distância
nem extrapolação; pausas (`trkseg` separados) nunca são atravessadas. Tempo parado dentro
do trecho conta. GPX sem horários continua aceito para mapas, mas não gera PRs; registros
manuais sem GPX também não participam. Editar distância/duração não altera os horários GPS;
excluir a atividade ou substituir seu GPX recalcula o ranking, sem afetar badges.
O cálculo lê um percurso por vez e mantém somente três resultados por distância;
o custo da consulta cresce com os percursos/pontos do usuário, sem cache persistente.
Percursos corrompidos ou com horários decrescentes são ignorados com aviso em log,
sem interromper o cálculo das demais atividades.

### Conquistas (badges)

Catálogo independente dos desafios, com 19 badges fixos (`BadgeCode`), desbloqueados
permanentemente conforme o histórico de atividades do usuário; uma vez concedida, uma
badge nunca é revogada (`user_badges`, migração `V10`). `GET /achievements/me` retorna
todas as 19 entradas (`code`, `name`, `description`, `unlocked`, `unlockedAt`), incluindo
as ainda bloqueadas. A avaliação roda a cada criação/edição/exclusão de atividade.
Quando dá para atribuir a badge a uma atividade específica, `unlockedAt` usa a data dessa
atividade (`activityDate`/`startedAt`), não o momento da avaliação — um registro manual
retroativo não aparece com a data de hoje. Badges agregadas entre várias atividades
(sequências de dias e Centurião) ainda usam o momento da avaliação, por falta de um
marco de data único atribuível.

15 badges têm critério computável com os dados atuais: primeiros passos e distâncias
oficiais (5 km/10 km/21 km/42 km), sequências de 7 e 30 dias, km do mês (Centurião),
horário da atividade (Madrugador 4h–7h, Coruja Noturna 22h–2h, Sol a Pino 11h–15h),
recorde pessoal batido, ritmo médio alvo atingido (Relâmpago, via meta `AVG_PACE`),
quatro semanas consecutivas de meta de atividades cumprida (Coração Forte) e exploração
de uma rota GPX com ponto inicial a mais de 2 km de qualquer início já registrado
(Explorador, heurística por clusterização, não estritamente cronológica).
4 badges ficam bloqueadas sem critério implementado por falta de fonte de dados
(Rei da Montanha/elevação, Faça Chuva/clima, Em Grupo/atividades coletivas, Campeão):
elas aparecem na vitrine como "Em breve" e nunca são concedidas nesta versão.

```json
{ "name": "Ana", "email": "ana@example.com", "currentPassword": "senha-atual" }
```

**Paginação de `GET /activities`:**

- Parâmetros: `page` (padrão `0`) e `size` (padrão `20`, entre `1` e `100`). Valores inválidos retornam `400`.
- Ordenação: `activityDate` decrescente e, em caso de empate, `createdAt` decrescente.
- A resposta é um objeto paginado, não mais um array:

```json
{
  "content": [
    { "id": "...", "type": "RUN", "date": "2026-09-30", "startTime": "22:00:00", "startedAt": "2026-10-01T01:00:00Z", "distanceKm": 5.2, "avgPace": "04:48", "durationSeconds": 1500 }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

**`GET /stats/evolution`:** retorna as últimas `weeks` semanas (padrão `8`, de `1` a `52`; valor inválido retorna `400`), da mais antiga para a semana atual, iniciando na segunda-feira. Semanas sem atividade vêm zeradas e com `avgPace` nulo. O pace médio da semana é a duração total dividida pela distância total.

```json
{
  "weeks": 2,
  "items": [
    { "weekStart": "2026-09-21", "km": 0.0, "activities": 0, "avgPace": null },
    { "weekStart": "2026-09-28", "km": 15.0, "activities": 2, "avgPace": "06:00" }
  ]
}
```

**Desafios (`/goals`):** o usuário pode ter vários desafios conquistados e, no máximo,
um ainda não conquistado por combinação de tipo/período. Criar outro do mesmo tipo/período
desativa apenas o não conquistado anterior.

| `type`        | `target`                               | Meta atingida quando                |
|---------------|----------------------------------------|-------------------------------------|
| `DISTANCE_KM` | distância total em km                  | km do período >= `target`           |
| `ACTIVITIES`  | número de atividades                   | atividades do período >= `target`   |
| `AVG_PACE`    | pace médio em segundos por km          | pace do período <= `target`         |

`period` é `WEEKLY` (segunda a domingo) ou `MONTHLY` (mês corrente). `GET /goals` devolve
`current`, `percentage` (0 a 100, sem `percentage` para `AVG_PACE`), `achieved`,
`achievedAt` e os limites do período (originais para conquistados).
Desafios de pace também trazem `targetPace` e `currentPace` no formato `mm:ss`.
`DELETE` de um desafio inexistente ou de outro usuário retorna `404`; se concluído, `409`.

```json
{ "type": "DISTANCE_KM", "period": "WEEKLY", "target": 30 }
```

As consultas por intervalo de datas usadas nas estatísticas não são paginadas, pois alimentam somas.

**Coach de IA (`POST /coach/ask`):** um agente com LLM local (Ollama, via Spring AI) responde
perguntas sobre os treinos do usuário autenticado. O modelo só acessa os dados dele por meio de
ferramentas de leitura (resumo de estatísticas, até 20 atividades recentes sem notas e desafios
ativos) e de uma ferramenta que **propõe** um desafio. O coach nunca cria desafios: a resposta traz
`suggestedGoal` (ou `null`) e o app, após a confirmação do usuário, envia `type`, `period` e
`target` para `POST /goals`. Se o Ollama estiver fora do ar, falhar ou não responder dentro de
`OLLAMA_READ_TIMEOUT` (padrão 90s, sem retentativa), a API retorna `503`.

O servidor não guarda a conversa: para perguntas de acompanhamento, o app envia em `history` até 10
mensagens anteriores, da mais antiga para a mais recente (`role` `USER` ou `ASSISTANT`, `content`
até 2000 caracteres). Os números sempre vêm das ferramentas, não do histórico.

```json
{
  "question": "E qual meta você sugere para a próxima semana?",
  "history": [
    { "role": "USER", "content": "Como foi minha semana?" },
    { "role": "ASSISTANT", "content": "Você correu 12 km em 3 atividades." }
  ]
}
```

Resposta:

```json
{
  "answer": "Você correu 12 km nesta semana. Que tal 15 km na próxima?",
  "suggestedGoal": { "type": "DISTANCE_KM", "period": "WEEKLY", "target": 15, "targetPace": null }
}
```

As respostas são geradas por um modelo pequeno e podem conter imprecisões; o coach não substitui
orientação médica. A decisão está registrada em [`docs/adr/0002-coach-ia-com-spring-ai-e-ollama.md`](docs/adr/0002-coach-ia-com-spring-ai-e-ollama.md).

**Exemplo de payload para `POST /activities`:**
```json
{
  "type": "RUN",
  "distanceKm": 5.2,
  "durationSeconds": 1500,
  "startedAt": "2026-11-27T22:00:00-03:00",
  "trainingType": "EASY",
  "perceivedEffort": "OK",
  "notes": "Treino leve de recuperação"
}
```

`startedAt` é opcional, mas clientes devem enviá-lo como data/hora ISO 8601 com o offset local do usuário.
A API persiste o instante em UTC e mantém `date`/`startTime` no horário local informado; também retorna
`startedAt` em UTC. O app converte esse instante para o fuso local do dispositivo ao exibir o histórico.
Para compatibilidade, um `startedAt` antigo sem offset e a omissão do campo são interpretados em
`America/Sao_Paulo`. Atividades antigas sem instante continuam usando seus campos locais `date` e `startTime`.

### Collection do Postman

Uma collection pronta com todos os endpoints está disponível em [`postman/correai-api.postman_collection.json`](postman/correai-api.postman_collection.json), junto com um environment em [`postman/correai-api.postman_environment.json`](postman/correai-api.postman_environment.json).

**Como importar:**
1. Abra o Postman → `Import` → selecione os dois arquivos da pasta `postman/`.
2. Selecione o environment **"correai-api - Local (Docker)"** no canto superior direito.
3. Execute primeiro `Auth > Criar usuário anônimo` — o script de teste salva o token nas variáveis `accessToken` e `userId` da collection.
4. As próximas requisições enviam `Authorization: Bearer {{accessToken}}` automaticamente.

A collection contém as pastas:
- **Auth**: criar usuário anônimo, login, refresh token e recuperação de senha (solicitar/confirmar).
- **Users**: cadastrar usuário com nome, e-mail e senha (`POST /users`), consultar o usuário autenticado (`GET /users/me`) e converter em conta (`POST /users/me/account`).
- **Activities**: listar (paginado), criar atividade (RUN/WALK) e um exemplo de payload inválido para testar as validações.
- **Perfil e arquivos**: alterar perfil e enviar ou consultar fotos e percursos GPX.
- **Stats**: resumo estatístico, evolução semanal e recordes pessoais do usuário.
- **Goals**: criar desafios (km, atividades e pace), listar progresso/conquistas; remover somente desafios sem conquista.
- **Coach**: perguntar ao coach de IA (requer Ollama).
- **Achievements**: consultar o catálogo completo de badges e o estado desbloqueado/bloqueado.
- **Actuator**: health check da aplicação.

## Configuração e Setup

### Pré-requisitos

- Docker e Docker Compose (forma recomendada de execução)
- Alternativamente, para rodar localmente sem Docker:
  - JDK 25
  - Maven (ou usar o wrapper `./mvnw` incluso no projeto)
  - PostgreSQL 16 rodando localmente
- Opcional, apenas para o coach de IA: [Ollama](https://ollama.com/download) (gratuito, roda localmente)

### Coach de IA (Ollama)

O coach usa um modelo local; não há custo por uso nem envio de dados a terceiros. Sem o Ollama, a
API sobe normalmente e apenas `POST /coach/ask` retorna `503`.

1. Instale o Ollama e baixe um modelo com suporte a *tool calling* (cerca de 2 GB):
   ```bash
   ollama pull qwen2.5:3b
   ```
2. Mantenha o Ollama em execução (ele escuta em `http://localhost:11434`).
3. Variáveis opcionais: `OLLAMA_BASE_URL` (padrão `http://localhost:11434`; com a API no Docker,
   use `http://host.docker.internal:11434`) e `OLLAMA_MODEL` (padrão `qwen2.5:3b`). Modelos
   maiores, como `qwen2.5:7b` ou `llama3.1:8b`, respondem melhor, mas exigem mais memória.
   `OLLAMA_READ_TIMEOUT` (padrão `90s`) limita a espera pela resposta; aumente-o em máquinas lentas.
   O timeout é aplicado por `spring.http.clients.*`, global, mas hoje só o Ollama usa cliente HTTP.

#### Ollama no Windows com API no Podman/WSL

Se `host.containers.internal` apontar para o gateway da rede de containers em vez
do Windows, o compose aceita `OLLAMA_HOST_IP` como alternativa. `OLLAMA_BASE_URL`,
quando definida, tem prioridade: remova essa variável do `.env` para usar o IP.

Com o Ollama acessível pela VM do Podman, execute no PowerShell:

```powershell
$env:OLLAMA_HOST_IP = (podman machine ssh 'ip -4 route show default' | Select-Object -First 1).Trim().Split(' ')[2]
if (-not $env:OLLAMA_HOST_IP) { throw 'WSL gateway not found' }
podman compose up -d --no-deps --force-recreate api
podman compose exec api printenv OLLAMA_BASE_URL
```

O último comando deve mostrar o gateway na URL do Ollama. Repita após reiniciar
o WSL se o IP mudar; o compose não descobre esse IP automaticamente. O Ollama deve
escutar em uma interface acessível pela VM, com acesso restrito por firewall, sem
exposição à internet.

### Perfis de configuração (`application.yaml`)

O projeto usa profiles do Spring. Com Jackson 3, a propriedade de datas é `spring.jackson.datatype.datetime.write-dates-as-timestamps` (antes ficava em `spring.jackson.serialization`).

- **dev** (padrão): conecta em `jdbc:postgresql://localhost:5432/correai`, com `ddl-auto: validate` (esquema gerido pelo Flyway) e SQL logado no console. Usa um segredo JWT de desenvolvimento; não use em produção.
- **prod**: espera as variáveis de ambiente `DB_URL`, `DB_USER`, `DB_PASSWORD` e `JWT_SECRET`, com `ddl-auto: validate`.

Todas as tabelas (inclusive `flyway_schema_history`) ficam no schema `correai`, criado pelo Flyway; nada é criado no `public`. O nome pode ser trocado com `DB_SCHEMA`. Em bancos existentes, mova as tabelas antes com `ALTER TABLE ... SET SCHEMA correai` ou recrie o banco de dev.

Variável opcional `CORS_ALLOWED_ORIGINS` (lista separada por vírgulas; padrão `http://localhost:3000,http://localhost:5173`) define as origens permitidas pelo CORS.

### Migrações de banco (Flyway)

O esquema é versionado em `src/main/resources/db/migration` (`V1__init_schema.sql` … `V17__finalize_challenge_participations.sql`). Bancos já existentes criados pelo `ddl-auto` são adotados automaticamente (`baseline-on-migrate`). Alterações de esquema devem virar novas migrações `V<n>__descricao.sql`. Os testes usam H2 com `create-drop` e o Flyway desabilitado.

### Rodando com Docker Compose (recomendado)

Primeiro, inicie o PostgreSQL pelo projeto `infra-local` e aguarde até que esteja pronto.
O banco `correai` deve existir e o usuário `dev` deve ter acesso a ele. A API usa
a rede externa `infra-local_default`, criada pelo Compose do `infra-local`.

```bash
# no diretório do infra-local
docker compose up -d postgres

# neste diretório, build + subir a API
docker compose up --build

# subir em background
docker compose up -d
```

A API ficará disponível em `http://localhost:8080`. O PostgreSQL do `infra-local` é exposto na porta `5432` do host.

> **Nota (Linux):** dependendo da configuração do Docker no seu sistema, pode ser necessário usar `sudo docker compose ...`.

**Outros comandos úteis:**
```bash
# parar a API (não afeta o infra-local)
docker compose down

# reiniciar a API
docker compose restart

# ver logs da API
docker compose logs
docker compose logs -f
docker compose logs -f api

# acessar o shell do container da API
docker compose exec api sh
```

Para consultar logs ou acessar o PostgreSQL, execute `docker compose logs -f postgres`
ou `docker compose exec postgres psql -U dev -d correai` no diretório do `infra-local`.

### Rodando localmente sem Docker

1. Suba um Postgres 16 local (ou inicie o serviço `postgres` no diretório do `infra-local`).
2. Ajuste, se necessário, as credenciais em `src/main/resources/application.yaml` (profile `dev`).
3. Execute a aplicação:
   ```bash
   ./mvnw spring-boot:run
   ```

### Build do projeto

```bash
./mvnw clean package
```

O artefato gerado ficará em `target/api-0.0.1-SNAPSHOT.jar`.

O ambiente local precisa apontar `JAVA_HOME` para um JDK 25. O build da imagem
Docker executa `mvn clean verify` com Temurin 25 antes de criar a imagem de
runtime.

### Segurança das dependências

O projeto está no Spring Boot 4.1.1, que corrige as CVEs do Spring Framework 6.2, Spring Data JPA e Micrometer que não tinham patch na linha 3.5. O `pom.xml` mantém overrides de versões gerenciadas pelo BOM para corrigir CVEs ainda abertas nelas:

- `tomcat.version` = `11.0.26`
- `jackson-bom.version` = `3.1.7`
- `jackson-2-bom.version` = `2.21.7` (Jackson 2 trazido pelo springdoc)
- `logback.version` = `1.6.5`

Revise esses overrides a cada atualização do Spring Boot e remova-os quando o BOM já trouxer versões corrigidas. A última varredura no OSV.dev das 121 dependências resolvidas não encontrou vulnerabilidades.

### Rodando os testes

```bash
./mvnw test
```

Os testes utilizam **H2** em memória, isolando-os de uma instância real do Postgres.

Além disso:

- `PostgresPersistenceTest` usa **Testcontainers** (PostgreSQL 16) para executar as migrações Flyway e validar o mapeamento JPA contra um Postgres real. Requer Docker; sem Docker o teste é ignorado (assim o build dentro do `Dockerfile` continua funcionando).
- `HexagonalArchitectureTest` usa **ArchUnit** para garantir as fronteiras da arquitetura (domínio sem dependência de framework, application sem adapters, adapters `in` e `out` isolados).

O tempo vem de um `Clock` injetado (`BeanConfig`), e o cálculo de streak fica em `StreakCalculator`, compartilhado pelos casos de uso de atividade e estatísticas.

## Estrutura de pastas (resumo)

```
correai-api/
├── docker-compose.yml
├── Dockerfile
├── pom.xml
├── src/
│   ├── main/
│   │   ├── java/com/correai/api/...
│   │   └── resources/application.yaml
│   └── test/
│       ├── java/com/correai/api/...
│       └── resources/application.yaml
```

> Em produção (`prod`) o Swagger UI e `/v3/api-docs` ficam desativados.
