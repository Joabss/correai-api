# ADR 0002 - Coach de IA com Spring AI e Ollama

- Status: aceita
- Data: 2026-12-09

## Contexto

O usuario quer um "coach" que converse sobre os treinos e sugira desafios a partir
dos dados reais (estatisticas, atividades e desafios). Restricoes confirmadas pelo
usuario em 2026-12-09:

- sem custo com plataformas de IA neste momento;
- integracao via Spring AI 2.x com Ollama;
- escopo: ferramentas de leitura e criacao de desafios somente com confirmacao do usuario.

## Decisao

- Usar o starter `spring-ai-starter-model-ollama` (BOM `spring-ai-bom` 2.1.0, compativel
  com Spring Boot 4.1) e um modelo local executado pelo Ollama (padrao `qwen2.5:3b`,
  configuravel por `OLLAMA_MODEL`).
- Manter a arquitetura hexagonal:
  - `domain/port/in/coach/AskCoachUseCase`: caso de uso exposto em `POST /coach/ask`;
  - `domain/port/out/coach/CoachModelPort`: contrato do modelo de linguagem;
  - `domain/port/out/coach/CoachToolbox`: ferramentas disponiveis ao modelo, implementadas
    em `application` e vinculadas ao usuario autenticado de cada requisicao;
  - `adapter/out/ai/SpringAiCoachModelAdapter`: traduz a toolbox para `@Tool` do Spring AI.
- O modelo nunca recebe o `userId` nem pode escolher de quem sao os dados: a toolbox ja
  esta presa ao usuario do JWT. Identificadores e notas das atividades nao sao enviados.
- O coach so **propoe** desafios. A sugestao volta em `suggestedGoal`; o app cria o desafio
  pelo `POST /goals` existente apos a confirmacao. Nao ha estado pendente no servidor.
- Falhas do modelo viram `CoachUnavailableException` e HTTP `503`.
- Historico de conversa sem estado no servidor: o cliente envia em `history` ate 10 mensagens
  anteriores (`USER`/`ASSISTANT`, ate 2000 caracteres cada), inseridas entre o prompt de sistema
  e a pergunta. O historico nao e confiavel (o cliente pode forja-lo), por isso o prompt o trata
  apenas como contexto e os dados sempre vem das ferramentas presas ao usuario do JWT.
- Timeout: `spring.http.clients.read-timeout` (`OLLAMA_READ_TIMEOUT`, padrao 90s, para cobrir a
  carga a frio do modelo) e `connect-timeout` de 5s. A configuracao e global, mas hoje o unico
  cliente HTTP da API e o do Ollama. `spring.ai.retry.max-attempts: 0`, pois no Spring AI 2.x o
  valor equivale a `maxRetries`; com retentativas, o pior caso multiplicaria o timeout.

## Alternativas consideradas

- APIs pagas (OpenAI, Anthropic, Gemini): melhor qualidade, mas com custo por token e envio
  de dados pessoais a terceiros. Podem ser adotadas depois trocando apenas o starter e a
  configuracao, sem mudar dominio ou aplicacao.
- Cliente HTTP proprio para o Ollama: menos dependencias, mas exigiria implementar o laco
  de *tool calling* manualmente.
- Permitir que o modelo crie desafios diretamente: rejeitado, pois uma resposta errada do
  modelo alteraria dados do usuario sem consentimento.

## Consequencias

- Custo zero de uso; exige maquina com memoria para o modelo (cerca de 2 GB para `qwen2.5:3b`).
- Modelos pequenos podem errar ou ignorar ferramentas; o prompt proibe inventar numeros, mas
  as respostas nao sao garantidas.
- Sem rate limiting; cada pergunta ocupa uma thread durante a geracao, por ate `OLLAMA_READ_TIMEOUT`.
- Guardar o historico no servidor (tabela de conversas) foi adiado: exigiria migracao,
  retencao e exclusao de dados; o historico no cliente basta para o app atual.
- O app Flutter precisa de uma tela de coach que exiba a sugestao e chame `POST /goals`.
- RAG (base de conhecimento com pgvector) fica para uma decisao futura.

## Validacao

Em 2026-12-09, `mvnw test` passou com testes do dominio, aplicacao, adapter (modelo
simulado) e controller, alem das regras ArchUnit. Nao houve teste com um modelo Ollama real.
Em 2026-12-17, testes cobriram a ordem do historico no prompt, a validacao de `history` e o
timeout contra um servidor HTTP lento (`OllamaTimeoutIntegrationTest`: `503` sem retentativa).
