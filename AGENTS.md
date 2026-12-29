# AGENTS.md — Java Agent Development Guide

## Главный архитектурный закон

Перед разработкой и ревью читать [главный закон Base](https://github.com/FerrPOINT/services-base/blob/a25aefd6381088aef3f1d7b2f30b8e4aa2fc5e0f/docs/REPO_STANDARDS.md#current-contract-and-modes),
принятый владельцем 2026-11-16: одна актуальная реализация, контракт и источник
истины. Никаких дубликатов, соседних legacy-версий, compatibility-обёрток и fallback
на старое, включая readers. Данные переводятся штатной миграцией в актуальную
модель; заменённые структуры и код удаляются. Бизнес-данные, аудит и применённые
миграции сохраняются по закону Base, без старого parser/verifier рядом.
Это главный критерий приёмки; зелёные тесты его не заменяют. Прежние разрешения
переходной совместимости отменены; существующее нарушение фиксируется как долг,
а не исключение. Закон не разрешает удалять данные или менять production.

## Docker и Kubernetes

Поддерживаются обычный Docker/Compose без Kubernetes и Kubernetes. Общие API,
данные, настройки и правила исполнения сохраняют одинаковый смысл в обоих
режимах; особенности оркестратора принадлежат deployment-адаптерам.
Перед изменением runtime/config/storage/runner читать [стандарт Base](https://github.com/FerrPOINT/services-base/blob/29a709834fba54a823873b82050731333d7e3d97/docs/REPO_STANDARDS.md#поддержка-docker-и-kubernetes).
Затронутый сценарий проверять отдельно в обоих режимах на точном кандидате;
непроверенный режим оставлять открытым gate. Docs-only правки не требуют deploy
или пересборки. Ссылка фиксирует решение Base, не меняя SDK/UI/skills pins.

## Project Overview

Java-агент: Spring Boot 4.2.0 + Java 25 + Telegram bot + MCP. Gradle multi-project: `backend` (REST API, LLM, tools) + `telegram-bot` (61 команда, streaming, polling) + `cli` (92+ slash commands, REPL). Production (dev): 0.1.239; main накопил WP-3…WP-12 + upstream sync — ждёт релиза 0.1.239.

## Build & Test

GitHub Actions workflows are not used in this fork. Run the existing Gradle
gates locally; do not restore hosted workflows or Actions dependency updates.

Local verification and Docker use Temurin **25.0.4.1+1-LTS**; all Docker stages pin image
digests. The single committed wrapper at the repository root uses **9.9.2**
with a pinned distribution SHA-256. Select backend, bot or CLI by Gradle module.

```bash
cd /opt/dev/java-agent
./gradlew check                # workspace regression suite
./gradlew compileJava          # compile only
./gradlew bootJar              # build JAR
./gradlew slowTest             # @Tag("slow") integration tests
./gradlew jacocoTestReport     # coverage report
```

## Run

### `java -jar` (рекомендуется для реальных LLM-вызовов)

```bash
./gradlew :backend:bootJar
java -jar backend/build/libs/java-agent-backend-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=dev \
  --server.port=8090
```

Чистая JVM, нет Gradle daemon overhead, полный контроль памяти.

### `./gradlew bootRun` (для dev-итерации с noop/dev)

```bash
./gradlew :backend:bootRun --args='--spring.profiles.active=noop'
```

`maxHeapSize = 2g` установлен в `build.gradle` как страховка от OOM.
Gradle daemon (~500MB–1GB) + app heap разделят одну JVM — при
больших LLM-payloads памяти может не хватить. Для реальных нагрузок
используй `java -jar`.

### CLI (standalone, общается с backend через REST)

```bash
./gradlew :cli:bootJar
java -jar cli/build/libs/cli-0.0.1-SNAPSHOT.jar \
  --backend.url=http://localhost:8090 \
  --session.id=$(uuidgen)
```

CLI — отдельный Spring Boot модуль, не зависит от backend кода.
92 slash commands: `/new`, `/status`, `/compress`, `/undo`, `/checkpoint`,
`/rollback`, `/memory`, `/skills`, `/help`, `/exit`, `/diff`, `/credits`,
`/curator`, `/codex_runtime`, `/learn`, `/init`, `/refine`, `/heartbeat`,
`/loop`, `/suggestions`, etc.
SSE streaming для real-time token output. JLine autocomplete.

### Profiles

| Профиль | Назначение |
|---------|------------|
| `dev` | LiteLLM proxy / локальный endpoint, порт 8090, PostgreSQL localhost:5432 |
| `noop` | LLM-заглушка + H2 in-memory; для тестов и offline-разработки |
| `cli` | Активирует Picocli REPL |
| `prod` | Production endpoint (OpenAI / совместимый), INFO-логи |

### Key env vars

| Переменная | Назначение |
|------------|------------|
| `AGENT_MODEL_PROVIDER` | `openai-compatible`, `noop` |
| `AGENT_MODEL_BASE_URL` | URL endpoint |
| `AGENT_MODEL_API_KEY` | API-ключ |
| `AGENT_MODEL_NAME` | Название модели |
| `AGENT_MODEL_RETURN_THINKING` | reasoning_content echo для DeepSeek/Kimi/MiMo (default false) |
| `AGENT_MODEL_THINKING_FIELD_NAME` | Wire field name (default `reasoning_content`) |
| `AGENT_CORE_CODING_CONTEXT` | Coding posture: `auto`, `focus`, `on`, `off` (default `auto`) |
| `AGENT_VERIFY_ON_STOP` | Verify-on-stop guard (default false) |
| `AGENT_MCP_ENABLED` | Enable MCP clients including Repomix (default false) |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | PostgreSQL |
| `AGENT_SERVER_PORT` | Порт (default 8090) |
| `AGENT_BROWSER_CDP_URL` | URL Chrome DevTools Protocol |
| `BOT_DISPLAY_TOOL_PROGRESS` | Tool progress bubbles: `hidden`, `compact`, `verbose` (default `hidden`) |

## Tech Stack

| Component | Version |
|-----------|---------|
| Java | Temurin 25.0.4.1+1 LTS |
| Spring Boot | 4.1.0 |
| Gradle | 9.9.2 (корневой multi-project, Groovy DSL) |
| Lombok | 1.18.38 |
| MapStruct | 1.6.3 |
| LangChain4j | 1.21.0 |
| MCP Java SDK | 2.0.0 |
| Repomix | 1.18.0 (MCP server, npm) |
| PostgreSQL | 16 |
| Flyway | 12.4.0 |

## Architecture Best Practices

### 1. Layering

```
api (controllers + DTOs)
  ↓ mapper (MapStruct)
core (domain: AgentRuntime, tools, models)
  ↓ mapper (MapStruct)
persistence (JPA entities + repositories)
```

- Controllers не работают с entities напрямую — через мапперы.
- Domain models (`core.model`) — records, не entities.
- Bot layer — исключение: entities используются как domain models (нет отдельного mapping layer).

### 2. Lombok

**Mandatory:**

- `@RequiredArgsConstructor` + `@Slf4j` на всех Spring beans с final-зависимостями и чистыми конструкторами.
- `@Data` на JPA entities (`@Entity` + `@Data`).
- `record` для DTO и immutable core models.

**Forbidden:**

- Конструкторы с логикой (`HttpClient.new`, `Executors.new`, factory methods).
- Null-checks в конструкторе (`x == null ? "" : x`).
- `@Qualifier` на параметр (Lombok не поддерживает → manual constructor).
- Множественные конструкторы.

**`@PostConstruct` для derived fields:**

```java
@RequiredArgsConstructor
public class WebSearchTool {
    private final AgentProperties agentProperties;  // injected
    private int configuredLimit;                      // derived → non-final

    @PostConstruct
    void init() {
        configuredLimit = agentProperties.getWeb().getSearchResults();
    }
}
```

В unit-тестах: `new WebSearchTool(...); tool.init();`

**Inline init для runtime state:**

```java
private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "background-review");
    t.setDaemon(true);
    return t;
});
```

**Field order = constructor param order:** `@RequiredArgsConstructor` генерирует конструктор в порядке объявления полей. Проверяй порядок полей при миграции — call sites (тесты, `@Bean` methods) должны совпадать.

### 3. MapStruct

**Mandatory:**

- `@Mapper(config = MapStructConfig.class)` — `componentModel = "spring"`, `unmappedTargetPolicy = ERROR`.
- Мапперы в `persistence.mapper` (entity ↔ domain) или `api.mapper` (domain ↔ DTO).
- Unit-тесты: `Mappers.getMapper(X.class)` (не mock, не `@SpringBootTest`).
- В service-тестах: real mappers через `Mappers.getMapper(...)`.

**Conversion rules:**

- `roleToString(Role)` → `role.name().toLowerCase()` (e.g., "user", "assistant")
- `stringToRole(String)` → `Role.valueOf(role.toUpperCase())`, null → `Role.USER`
- `@Named` helper methods для non-trivial conversion
- `default` methods для conditional logic (switch, null checks, factory)

**Forbidden:**

- Mock мапперов в unit-тестах.
- Маппинг в bot layer (entities = domain models).
- `buildResponse` в сервисах, где DTO собирается из множества источников — ручная сборка.

### 4. Spring Patterns

**Self-invocation pitfall:**
`@Transactional` на методе, вызванном из того же класса, молча обходится (proxy не engaged). Fix: extract в отдельный `@Component`.

**`@Qualifier` + `@RequiredArgsConstructor`:**
Несовместимы. Если нужен `@Qualifier` на конструктор-параметр → manual constructor.

**Virtual threads:**
`ToolExecutionService` использует `Executors.newVirtualThreadPerTaskExecutor()` для параллельных tool calls.

**Health readiness:**
Только `db` — LLM/CDP сбои не блокируют readiness.

**Graceful shutdown:**
`server.shutdown: immediate` сохраняет режим завершения, выбранный при работе со Spring Boot 4.1.0.

### 5. Testing

- `slowTest`, real retry/backoff/timeout waits, live and E2E suites run only by explicit manual request. Do not attach them to `build`, `check`, ordinary PR/push CI, default coverage, or the default release verifier. Preserve the tests in the manual lane; do not weaken their assertions or production timeouts to make a build fast.
- Ordinary `test`/coverage keep the fast lane. Invoke `./gradlew :backend:slowTest` from the repository root, the manual integration workflow, or `python3 scripts/release_verify.py --run-slow` when that qualification is requested.

- Точное число тестов берётся из XML текущего прогона; исторические totals не подтверждают новый commit.
- Blocking LINE floors: fast backend 79.05%, manual combined backend 79.38%, bot 82.47%, source `docs/standards/coverage-baseline.json`. Tests precede the coverage ratchet; missing configured reports fail. The separate 80% backend summary is informational.
- Маппер-тесты: `Mappers.getMapper(X.class)`, edge cases (nulls, enums, empty collections).
- Service-тесты с `new`: вызывать `init()` после конструирования (для `@PostConstruct`).
- `@ExtendWith(MockitoExtension.class)` + `@Mock` для зависимостей; real mappers для mapping.
- `@Tag("slow")` для integration tests (Testcontainers, Spring context).
- `@Tag("live")` — отключены в CI, требуют external services.
- E2E: 28 HTTP scenarios + 35 CLI scenarios, run via `e2e/run_e2e.py` / `e2e/run_cli_e2e.py`.

### 6. Concurrency

- Virtual threads для tool execution (`Executors.newVirtualThreadPerTaskExecutor()`).
- `ConcurrentHashMap` для session-scoped state (interrupts, steer buffers, typing).
- Per-session `ReentrantLock` в `DefaultAgentRuntime` для concurrent turn protection.
- `queuedPrompt` is consumed once at turn preparation. Queue writes and read/consume share a short transaction protected by a pessimistic session-row lock; do not hold the turn lock around `/agent/queue` or split queue consumption across transactions. A prompt queued during an active turn belongs to the next turn.
- `ConcurrentLinkedDeque` для process output buffers (ProcessTool).
- `ScheduledExecutorService` для background tasks (review, typing, reconnect) — daemon threads.
- `TransactionTemplate` для programmatic transactions in streaming (не `@Transactional` — self-invocation).

### 7. Security

- SSRF protection: `SsrfSafeHttpClient` блокирует private/local IPs.
- File safety: `DefaultFileSafety` проверяет пути against allowed list.
- URL safety: `DefaultUrlSafety` валидирует URLs.
- Secret redaction: `DefaultRedactor` маскирует secrets в output.
- `redact-secrets` config (`agent.security.redact-secrets`): toggle masking of API keys, tokens, passwords in logs/output.
- `redact-pii` config (`agent.security.redact-pii`): toggle masking of PII (emails, phone numbers, IPs) in logs/output.
- Approval gate: destructive tools требуют одноразовое подтверждение через
  `ToolApprovalPolicy` и `ApprovalQueue`; текущий контракт — [tool approval](docs/tool-approval.md).
- Telegram auth: `agent.gateway.telegram.allowed-user-ids`, `allowed-usernames`, `allow-by-default`.

### 8. Configuration

- All settings in `application.yml` with env var overrides (`${ENV:default}`).
- `AgentProperties` (`@ConfigurationProperties`) — backend, `BotProperties` — telegram-bot.
- `RuntimeConfigService` — allows runtime override of the codex model without restart (via `/codex_runtime` CLI command or REST endpoint).
- `CreditsDto` — DTO for the `/credits` endpoint, reports token/credit usage per session.
- Curator config: `agent.curator.*` in `application.yml` controls the auto-curated kanban board (columns, WIP limits, labels).
- Memory limits: `agent.memory.char-limit` and `agent.user.char-limit` in `application.yml` cap memory and user input sizes.
- SOUL.md path: `agent.soul-md-path` in `application.yml` — configurable path to the soul/personality file (defaults to `~/.hermes/soul.md`).
- Profiles: `dev` (LiteLLM proxy), `noop` (H2 + mock LLM), `cli` (REPL), `prod` (production).
- Flyway migrations: `backend/src/main/resources/db/migration/`; vendor-specific migrations are in the sibling PostgreSQL and H2 directories.
- Repomix MCP: `agent.mcp.servers[0]` — stdio server `repomix --mcp --sandbox .`, enabled when `AGENT_MCP_ENABLED=true`. Config in `repomix.config.json`.
- Coding posture: `agent.core.coding-context` — `auto`/`focus`/`on`/`off`, controls workspace snapshot injection.
- Verify-on-stop: `agent.verify-on-stop.enabled` — nudges agent to run tests after code mutations (default false).
- Tool progress: `bot.display.tool-progress` — `hidden`/`compact`/`verbose`, controls per-tool Telegram bubbles (default `hidden`).
- Reasoning echo: `agent.model.return-thinking` + `agent.model.thinking-field-name` — reasoning_content echo-back for DeepSeek/Kimi/MiMo.

### 9. Bot Architecture

- 61 command, each `@Component` implementing `CommandHandler` interface.
- `CommandRegistry` — maps command names to handlers, resolves aliases.
- `GoalAutoContinueService` — automatically continues goal-driven agent loops until completion or user interrupt.
- `BotMessageProcessor` — central message dispatch.
- Streaming: `StreamEditor` edits messages in-place with rate limiting.
- Polling: `LongPollingService` + `ReconnectWatcher` (exponential backoff).
- Media: `MediaCache` (TTL 24h), `InboundMediaHandler` (photos, voice, documents).
- Session: `BotSessionEntity` — stores per-chat state (user, model, provider).
- Backend communication: `AgentBackendClient` — REST client with `@Qualifier("backendRestClient")`.
- Tool progress: gated on `bot.display.tool-progress` config (default `hidden` — no per-tool Telegram messages).

### 10. Hermes Parity (rounds 29–44)

| Round | Version | Feature |
|-------|---------|---------|
| 29 | 0.1.49 | ReplayCleanup — interrupted/dangling tool tails |
| 30 | 0.1.50 | Truncated tool call recovery (LENGTH + tool_calls) |
| 31 | 0.1.51 | ToolLoopGuardrail — dead-wired → wired |
| 32 | 0.1.52 | ToolResultStorage — dead-wired → wired |
| 33 | 0.1.53 | Re-stream data loss fix + close_interrupted_tool_sequence |
| 34 | 0.1.54 | ThinkingTimeoutGuidance + transport-kill patterns |
| 35 | 0.1.55 | CheckpointManager — dead-wired → wired |
| 36 | 0.1.56 | Streaming compression infinite loop cap |
| 37–38 | 0.1.57–58 | Verify-on-stop guard (sync + streaming) |
| 39–40 | 0.1.59–60 | CodingPostureResolver + platform propagation |
| 41 | 0.1.61 | reasoning_content echo-back (DeepSeek/Kimi/MiMo) |
| 42 | 0.1.62 | Deterministic call_id for blank tool-call IDs |
| 43 | 0.1.63 | Review prompts byte-identical to Hermes |
| 44 | 0.1.65 | Tool progress off + todo numeric ID |

### 10a. Full Parity Wave (docs/35, 2026-09-14)

| WP | Commit | Scope |
|----|--------|-------|
| WP-1 tail | `e8024563` | Delegate-completion coalescing (claimNextBatch, one target per batch, batch fencing) |
| WP-4 | `a38eba76`, `2aadcd7e`, `e2cfc5d3` | V56 profile runtime registry + audited config/env writes + dashboard ops ledger + session prune |
| WP-3 | `7ffebd98`, `1c29dd51` | V57 MCP config store + schema cache; V58 OAuth Code+PKCE + AES-GCM tokens + catalog install |
| WP-5 | `2d776ddb` | SkillHubInstaller staged+rollback, capability-based toolsets, ADR-014 |
| WP-6 | `4e304515` | V59 durable OpenAI Runs state machine + restart-safe event replay |
| WP-7 | `590a9fed` | V60 execute-code session_kernel (persistent driver, no local fallback) |
| WP-8 | `12d15b9f` | BrowserBackend port + explicit provider router + extension backend |
| WP-9 | `f974c67e`, `6d54c534` | V61 console tasks + cursor replay; PTY + pub channels (ADR-015) |
| WP-10 | `b06cedba` | MediaProvider capability matrix (honest provider exposure) |
| WP-11 | `04bfc6cb` | V62 attachment artifacts (dedupe, safe cache, receipts) |
| WP-12 | (this commit) | Remaining 501 inventory: describe-auto real (LLM), toolset env writes real (ProfileEnvStore), web-extract backend honest 400; docs/34/35 refreshed |

Remaining 501s are deliberate fail-closed guards: env reveal (ADR-013), shell hooks (no arbitrary commands), plugins (ADR-014), credential pool (deferred), unsupported prune filters (persisted-fields-only), standalone-deployment ObjectProvider guards.

### 11. Key Numbers

| Metric | Value |
|--------|-------|
| Java source files | 584 |
| Test files | 567 |
| `@RequiredArgsConstructor` | 210 files |
| `@Slf4j` | 210 files |
| `@Data` (JPA) | 20 files |
| MapStruct mappers | 10 |
| Bot commands | 61 |
| CLI slash commands | 92 |
| Backend endpoints | 140 |
| Flyway migrations | 30 (V1–V30) |
| Gradle modules | 4 (backend, telegram-bot, cli, shared) |
| Backend tests | 6834 |
| Bot tests | 1752 |
| CLI tests | 345 |
| E2E scenarios | 28 HTTP + 35 CLI + PG slowTests |
| Production version | 0.1.239 (dev) |

## Project Structure

```
backend/src/main/java/com/azhukov/agent/
├── api/           # REST controllers + DTOs + mappers (OpenAiMapper, DomainDtoMapper)
├── client/        # LLM clients (LangChain4j, NoOp, MCP, ReasoningEchoFamily)
├── config/        # AgentProperties, MapStructConfig, beans
├── core/          # Domain: AgentRuntime, tools, context, memory, skills, state, security
├── gateway/       # Telegram/webhook adapters + routing
├── persistence/   # JPA entities + repositories + mappers + Flyway
├── security/      # SSRF protection, safety validators, redacting log layout
├── service/       # AgentRuntimeService, AgentStreamingService, TTS, transcription
└── tools/         # @AgentTool implementations

telegram-bot/src/main/java/com/azhukov/agent/bot/
├── api/           # Bot API DTOs
├── auth/          # Authorization, pairing
├── batch/         # Text/photo batch debouncers
├── client/        # TelegramClient, RestClient config
├── commands/      # 61 command handler + CommandRegistry (+ GoalAutoContinueService)
├── config/        # BotProperties, BotConfig, DisplayConfig
├── core/          # BotMessageProcessor, AgentBackendClient, StreamingOrchestrator
├── formatting/    # Markdown converter, response filter
├── media/         # Media cache, inbound media, location
├── polling/       # Long polling, reconnect watcher
├── session/       # BotSessionEntity, BotSessionStore
├── streaming/     # StreamEditor, ToolEmojiMap
├── typing/        # TypingManager
└── webhook/       # Webhook secret validator

cli/src/main/java/com/azhukov/agent/cli/
├── BackendClient.java         # REST client to backend
├── CliApplication.java         # Spring Boot main
├── CliConfig.java             # RestClient + ObjectMapper beans
├── CliReplRunner.java         # CommandLineRunner entry
├── ReplLoop.java              # JLine interactive REPL
├── MarkdownRenderer.java      # ANSI color markdown
├── SlashCommandRegistry.java  # 92 slash commands
├── SlashCompleter.java        # JLine autocomplete
├── SlashAutoSuggest.java      # Inline suggestions
└── LearnInitCommands.java     # /learn, /init, /refine commands
```

## Deployment

- `docker-compose.yml` — production (порт 8080, PostgreSQL 5432)
- `docker-compose.local.yml` — local dev (порт 18090, PostgreSQL 18091)
- Dockerfile: `eclipse-temurin:25-jre-noble` + Chromium runtime deps
- Bot: separate Spring Boot app with shared PostgreSQL (Flyway `flyway_bot_schema_history`)
- Deploy ladder: bootJar → cp to `/opt/java-agent/lib/` → ln -sfn latest → systemctl restart → health check :8090/:8091

## Repomix

Repomix (github.com/yamadashy/repomix, MIT, npm v1.18.0) — repository-to-text packing for AI context.
Integrated as stdio MCP server providing 6 tools: `pack_codebase`, `pack_remote_repository`,
`read_repomix_output`, `grep_repomix_output`, `generate_skill`, `attach_packed_output`.
Config: `repomix.config.json` (Java/YAML/Gradle/SQL files, exclude build/).
Enabled when `AGENT_MCP_ENABLED=true`.

## Conventions

Full conventions doc: `backend/docs/conventions.md`

## Documentation & Test Standard (2026-09-20)

Полный текст: [docs/standards/documentation.md](docs/standards/documentation.md). Кратко:

**Javadoc**

- Классы ≥50 строк обязаны иметь class-level javadoc (1–3 строки контракта, WHY-суть; не пересказ имени).
- Методы — javadoc только на кросс-пакетных контрактах (port-интерфейсы, сервисные API, `@AgentTool`). Getters/`@Override`/Lombok — нет.
- Запрещены формулировки-вода: "responsible for", "provides functionality", "utility class", "This method is used to" (линтер DOC002).
- Комментарии в коде — только WHY (обходы багов, parity-ссылки `// Hermes parity: file.py:line`), без пересказа кода.
- `@AgentTool.description` — контракт для LLM: когда звать, что вернёт, когда падает. Образец — `TerminalTool`.

**Тесты (обязательное сопровождение кода)**

- Новая логика → unit-тесты с граничным и негативным кейсом.
- Багфикс → regression-тест, красный до фикса.
- Refuse/error-ветка backend → lane в бот-классификаторе `StreamingOrchestrator.toUserFriendlyError` + тест.
- Строковые сравнения провайдер-мета (`finishReason`) → `equalsIgnoreCase`; тест гоняет оба регистра (sync="LENGTH", streaming="length").
- Новый seam/setter → тест, доказывающий реальный вызов (dead-wiring класс багов).
- Запрещены change-detector'ы, тесты-читающие-исходники, моки там где дёшев real-path.

**Enforcement (CI, job `docs`)**

- `python3 scripts/check_docs_standard.py` — ratchet против `docs/standards/coverage-baseline.json` (DOC001/DOC002/DOC003 + LINE coverage per модуль). Нарастание нарушений или падение coverage ниже baseline = красный CI.
- Baseline повышается только осознанно: вместе с новыми тестами, `--update-baseline`, коммит "chore: raise docs baseline".
- Текущий долг: backend 513×DOC001 / bot 58 / cli 6; LINE backend 79.15% / bot 82.16%. Гасить пакетами из bottom-списка, не разом.

## Общий UI платформы

Для будущего web UI свободная строка с подсказками использует AutocompleteInput Base, закрытый
выбор — Select, удалённый каталог — SearchableSelect. Это правило не добавляет
frontend-зависимость Java CLI или Telegram.

При разработке web-интерфейса использовать публичные компоненты Base и стандарт
docs/platform/CHOICE_CONTROLS.md: Select, MultiSelect, SearchableSelect.
Общие механизмы и оформление принадлежат Base; данные и правила — продукту.
Текущие Java/CLI/Telegram-модули не получают фиктивную frontend-зависимость.

## Разработка UI со справочником Base

Открытая страница справочника может быть новее зависимости продукта: сверять
контракт по принятому UI pin. Если поиск пуст, уточнить запрос/фильтры и
проверить рецепты; отсутствие API проверить отдельно в актуальном Base.
Общий контракт добавлять в Base вместе с metadata и примером, затем явно
обновлять UI pin потребителя. Локальная копия не заменяет эту интеграцию.

При работе над web UI читать [маршрут разработки со справочником Base](https://github.com/FerrPOINT/services-base/blob/f7998b33d87e9ade59bbd6907a8145a70b0b8c00/base-modules/ui/reference/guides/agent.md).

Для компоновки и ревью web UI применять [рабочий маршрут Base](https://github.com/FerrPOINT/services-base/blob/f7998b33d87e9ade59bbd6907a8145a70b0b8c00/docs/platform/DESIGN_SYSTEM.md#рабочий-маршрут-изменения-ui):
задача → контракт → группы полей → применимые состояния → доказательство.
Source guard, unit и browser-приёмка различаются; ссылка на правила не обновляет UI/SDK/skills pins.

CLI можно читать из выбранного Base checkout на Node 22 без установки пакетов:
из корня Base `node base-modules/ui/tools/ui-reference/cli.mjs check`, затем
`search "задача"`, адресный `show` и один `example`. Явно фиксировать исследуемый
Base SHA; отсутствие UI pin не означает adoption нового UI. Java/CLI/Telegram
не получают фиктивных frontend-зависимостей. Полный каталог в контекст не загружать.

Button, Input, Textarea, Checkbox, RadioGroup/Radio, Switch, меню, Card, Table, Disclosure,
Dialog, ActionGroup и Toaster/toast использовать из публичного @pdlc/ui. Общий дефект
исправлять в Base; продукт сохраняет данные, права и сохранение. Прямой Sonner,
копии примитивов и продуктовые определения общих tokens не добавлять.
Брендинг применяется общим runtime; draft preview изолируется BrandingScope.
Строки явных действий используют ActionGroup (SSR — action_group): перенос и gap
принадлежат Base, внешние margin/width/grid — экрану. Выбор значения использует
RadioGroup/Select; контекст ресурса не превращается в фиктивную строку действий.
Канонический контракт — Base docs/platform/DESIGN_SYSTEM.md и docs/BRANDING.md.
UI/SDK/skills pins независимы; source-изменения не означают установку.

В web UI одно значение из видимых вариантов использует RadioGroup, режимы — appearance="segmented",
вкладки с панелями — Tabs; закрытые списки — Select/MultiSelect. Сверять UI pin.
Стандарт относится к web UI при его наличии; CLI/Telegram не получают фиктивных frontend-зависимостей.

## Подписи и карточки вариантов выбора

После проверки API в принятом UI pin используйте label или children Checkbox/Radio
для обычной подписи, appearance="card" — для варианта с рамкой и описанием.
Не копируйте label с border/rounded/padding и не оборачивайте такой выбор в
Card asChild. Base владеет hit target, focus, checked/disabled и нативной формой;
продукт — данными, правами и обработчиком. Внешняя grid/flex-компоновка допустима.
SSR использует checkbox_control/radio_control с appearance='card'; отдельный
click-handler или повторное input/change для оформления не нужен.
Контракт и пример: Base docs/platform/CHOICE_CONTROLS.md, pdlc-ui example Checkbox --case cards.

Правило применяется к веб-интерфейсу, когда он разрабатывается. CLI/Telegram
не получают React-зависимость или фиктивные общие компоненты.


Видимый выбор файла использует `Input type="file"` Base: кнопка выбора,
focus и disabled следуют теме и branding. Native файловый диалог остаётся у ОС;
чтение, проверка содержимого/размера и отправка — у продукта. Скрытый технический
file input за Button допустим; видимый raw input не добавлять. Для обновления
оформления сверять UI pin; CLI/Telegram без web UI не получают новых зависимостей.

Подписи web-полей оформлять публичным Label; подпись/подсказку/ошибку одного
поля — FormField Base. Продукт сохраняет текст, htmlFor/id, required, данные
и обработчики; не копировать типографику подписи и фон/рамку/радиусы/padding
Input/Textarea. Внешняя компоновка, высота Textarea и моноширинный код допустимы.
Правило применяется при наличии web UI; CLI/Telegram не получают фиктивных npm-зависимостей.

## Проверка Git-гигиены

Перед коммитом: `python3 -B scripts/check_repository_hygiene.py --index`.
Перед публикацией проверять точный кандидат через `--ref <commit>`. Установка
hooks и допустимые артефакты: [правила](docs/REPOSITORY_HYGIENE.md).
Копии проверки принадлежат Base; SDK/UI pins не меняются.

## Состав репозитория

Хранить актуальные исходники, документацию и используемые fixtures/эталоны.
Не коммитить recovery-пакеты, сырые логи и результаты каждого прогона; использовать
существующие CI artifacts и компактный итог в PR. Нужные скриншоты сохраняются
для действующей документации, дизайна или регрессий. Завершённые планы и handoff
не образуют второй архив: история остаётся в Git.
Правила и проверки: [REPOSITORY_HYGIENE](docs/REPOSITORY_HYGIENE.md).
