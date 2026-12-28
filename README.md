<p align="center">
  <img src="docs/evidence/java-agent-banner.svg" alt="Java Agent - Spring Boot agent runtime with tools, MCP, Telegram and CLI" />
</p>

<p align="center">
  <a href="#overview"><img src="https://img.shields.io/badge/Обзор-111827?style=for-the-badge" alt="Обзор" /></a>
  <a href="#capabilities"><img src="https://img.shields.io/badge/Features-3f161d?style=for-the-badge" alt="Features" /></a>
  <a href="#stack"><img src="https://img.shields.io/badge/Stack-7f1d1d?style=for-the-badge" alt="Stack" /></a>
  <a href="#api"><img src="https://img.shields.io/badge/API-9a3412?style=for-the-badge" alt="API" /></a>
  <a href="#cli"><img src="https://img.shields.io/badge/CLI-bf3d24?style=for-the-badge" alt="CLI" /></a>
  <a href="#boundaries"><img src="https://img.shields.io/badge/Safety-b45309?style=for-the-badge" alt="Safety" /></a>
  <a href="#quality"><img src="https://img.shields.io/badge/Quality-78350f?style=for-the-badge" alt="Quality" /></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-25-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 25" />
  <img src="https://img.shields.io/badge/Spring_Boot-4.2.0-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 4.2.0" />
  <img src="https://img.shields.io/badge/Gradle-9.9.2-02303A?style=flat-square&logo=gradle&logoColor=white" alt="Gradle 9.9.2" />
  <img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL 16" />
  <img src="https://img.shields.io/badge/Flyway-12.4-CB0200?style=flat-square" alt="Flyway 12.4" />
  <img src="https://img.shields.io/badge/LangChain4j-1.18-111827?style=flat-square" alt="LangChain4j 1.18" />
  <img src="https://img.shields.io/badge/MCP-2.0-7C3AED?style=flat-square" alt="MCP 2.0" />
  <img src="https://img.shields.io/badge/Telegram-Gateway-26A5E4?style=flat-square&logo=telegram&logoColor=white" alt="Telegram gateway" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/JUnit-green?style=flat-square" alt="JUnit" />
  <img src="https://img.shields.io/badge/Testcontainers-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Testcontainers" />
  <img src="https://img.shields.io/badge/Jacoco-80%25%20LINE%20gate-0A9EDC?style=flat-square" alt="Jacoco 80% LINE gate" />
  <img src="https://img.shields.io/badge/CI-.github%2Fworkflows%2Fci.yml-15803d?style=flat-square" alt="Repository CI" />
  <img src="https://img.shields.io/badge/source--available-not%20open%20source-7F1D1D?style=flat-square" alt="Not open source" />
</p>

---

## 🎯 Позиционирование

**Java Agent** — Java/Spring Boot agent-платформа для FerrPOINT: LLM runtime, OpenAI-compatible API, built-in tools, MCP client/server, Telegram gateway и standalone CLI REPL.

`AGENTS.md` — канонический development guide; README — публичная точка входа.

<a name="overview"></a>

## 📌 Snapshot

| Поле | Значение |
|---|---|
| Модули | `backend`, `telegram-bot`, `cli` (+ `shared` DTO) |
| Runtime | Temurin 25.0.4.1+1 LTS, Spring Boot 4.2.0; Gradle 9.9.2 (единый workspace) |
| Data | PostgreSQL 16, JPA/Hibernate, Flyway |
| AI/tooling | LangChain4j 1.18, MCP Java SDK 2.0, Repomix MCP, built-in tool registry |
| Interfaces | REST/SSE, OpenAI-compatible `/v1/*`, Telegram bot, CLI REPL |
| Base workspace | Local Compose: API `1180`, PostgreSQL `1181`, Telegram gateway `1182`, SearXNG `1183` (all loopback-only) |
| Тесты | 6221 (backend 4710 + bot 1511), 567 файлов, 0 падений |
| License | FerrPOINT Proprietary Source-Available Evaluation License v1.0 |

Для анализа HEIC и AVIF при запуске backend напрямую на Linux нужны
`libvips-tools`, декодеры libheif для HEVC и AV1 и `util-linux`. Образы backend уже включают эти зависимости.

<a name="capabilities"></a>

## ✨ Features

| Feature | Описание |
|---|---|
| Agent runtime | Sync и SSE chat, sessions, checkpoints, rollback и undo. |
| OpenAI-compatible API | Chat completions, streaming, models, capabilities и toolsets. |
| Built-in tools | File, terminal, web, browser, memory, skills, cron, delegation, TTS, image generation и vision. |
| Context engine | Compression, history sanitizing, replay cleanup и runtime settings. |
| Memory loop | Background review с approval gate и prompt injection одобренных фактов. |
| MCP | Client/server, dynamic tool discovery и Repomix integration. |
| Telegram gateway | Streaming, media handling, model override, steer mode, busy-ack, group filters и inline keyboards. |
| CLI REPL | 92 slash-команды, SSE streaming, JLine autocomplete и markdown rendering. |
| Deployment/test matrix | Production, local и E2E compose-профили, Flyway migrations и большой regression suite. |

Файлы для Telegram публикуются явным инструментом `publish_file` из набора `file`.
Он потоково публикует выбранный файл с действующими файловыми правами,
без отдельного ограничения размера публикации,
сохраняет его для текущего владельца и сессии и возвращает `MEDIA:artifact:<id>`.
Эту ссылку нужно включить в финальный ответ; успешная публикация сама по себе
не подтверждает доставку в Telegram. Обычные записи файлов не отправляются автоматически.

<a name="stack"></a>

## 🔧 Core Stack

| Layer | Stack |
|---|---|
| Backend | Java 25, Spring Boot 4.2.0, Spring Framework 7, Spring Security, WebSocket, Actuator |
| Persistence | PostgreSQL 16, JPA/Hibernate, Flyway 12, Testcontainers |
| LLM/MCP | LangChain4j 1.25.0, OpenAI-compatible clients, MCP Java SDK 2.2.1, Repomix |
| CLI | Spring Boot, Picocli, JLine 4.7.1, ANSI Markdown renderer |
| Bot | Telegram Bot API client, polling/webhook, streaming/edit-message delivery |
| Codegen/helpers | Lombok, MapStruct, Jackson 3, Pebble templates, Resilience4j |

<a name="quick-start"></a>

## 🚀 Быстрый старт и поставка

Запускайте принятый образ Java Agent из явно выбранного инициализированного
workspace штатной [командой Base](https://github.com/FerrPOINT/services-base/blob/main/deploy/WORKSPACE_MANAGEMENT.md#команды).

```bash
pwsh -NoProfile -File /path/to/workspace/workspace.ps1 Start -Service java-agent-backend -Python python3
```

Base проверяет профиль, runtime и ресурсы выбранного workspace. Для нового образа
используйте `Build` и `Apply` того же workspace. Compose-файлы Java Agent
предназначены для standalone-окружений и изолированных проверок.

Пути состояния, права, перенос старого writable layer, rollback и TTL описаны
в [контракте хранения](docs/architecture/storage.md).

The CLI image packages `LICENSE`, `NOTICE`, and `THIRD_PARTY_NOTICES.md`
inside its executable JAR under `META-INF`, alongside the license metadata.
Profile regression tests load the shipped `application.yml` and verify that
`AGENT_MODEL_*` overrides retain priority over legacy Ollama/OpenAI variables,
while the legacy settings and operational defaults continue to work.
CI enforces the existing backend and bot coverage floors after all module
tests finish; a missing required LINE report fails the gate.

| Compose file | Назначение |
|---|---|
| `docker-compose.dev.yml` | Standalone-шаблон backend и Telegram-бота |
| `docker-compose.prod.yml` | Production-like stack на порту `8080` с PostgreSQL `5432` |
| `docker-compose.local.yml` | Local dev fixture на `18090`/`18091` |
| `docker-compose.e2e.yml` | E2E testing stack |

Docker images используют `eclipse-temurin:25-jre-noble`; slim-образы ставят Chromium at runtime.

### Роли PostgreSQL для чатов и журнала запусков

Политики доступа по профилю действуют на таблицы `openai_run_states`,
`openai_run_events`, `sessions`, `messages` и `session_cli_state`.
Применяйте цепочку Flyway под владельцем схемы
отдельно от работы приложения. Для запуска backend укажите рабочую роль
в `DB_USER` и выключите Flyway через `SPRING_FLYWAY_ENABLED=false`.

Те же политики защищают память, вложения, конфигурацию, схемы и OAuth MCP.
При заданном `AGENT_PROFILE_BASE_DIR` или наличии стандартного каталога
`profiles` backend принимает только подключения с действующими политиками
на всех защищённых таблицах. Это относится и к запросам без выбранного профиля.

Рабочей роли нужны доступ к схеме, операции с данными и права на используемые
последовательности. Создавайте рабочую роль с `NOSUPERUSER` и `NOBYPASSRLS`.
Владение таблицами, создание объектов в схеме и доступ к истории Flyway
принадлежат роли миграции.
Разрешите ей `EXECUTE` на `java_identity_profile_reference_count(text, text, text)`.
Функция возвращает счётчик ссылок и признак неразрешённой ссылки для служебной
проверки идентичности. Для OAuth callback разрешите рабочей роли `EXECUTE`
на `java_mcp_oauth_callback_profile(text, text)`. Она возвращает профиль
по точному состоянию и имени сервера без содержимого OAuth-записи.

Под рабочей ролью `row_security_active` должна вернуть `true` для этих таблиц.
Подключение без выбранного профиля должно получать пустые чаты и журнал запусков.
Общий список в панели управления использует отдельную область только для чтения
метаданных. Полные сообщения читаются в области конкретного профиля.

<a name="api"></a>

## 🔌 API

| Endpoint | Назначение |
|---|---|
| `POST /api/v1/agent/chat` | Sync chat |
| `POST /api/v1/agent/session/{sessionId}/compress` | Сжать контекст выбранной сессии |
| `GET /api/v1/agent/bundles` | Список установленных бандлов |
| `GET /api/v1/agent/skills/{name}` | Содержимое навыка по имени |
| `POST /api/v1/agent/chat/stream` | SSE streaming chat |
| `POST /api/v1/agent/steer` | Inject message в активный run |
| `POST /v1/chat/completions` | OpenAI-compatible chat completions |
| `GET /v1/models` | Model list |
| `GET /v1/capabilities` | Machine-readable capabilities |
| `GET /v1/toolsets` | Toolsets и tools |
| `GET/POST /api/v2/sessions` | Session list/create |
| `GET/POST /api/v1/admin/users` | Multi-user admin: create/list users |
| `POST /api/v1/admin/users/{id}/keys` | Issue per-user API key (raw key возвращается один раз) |
| `DELETE /api/v1/admin/users/keys/{keyId}` | Revoke an API key |
| `GET /health` | Safe runtime health summary |
| `GET /bot/health` (gateway) | Состояние процесса bot-сервиса; не end-to-end проверка Telegram API |

Сжатие использует ID сессии из пути. Необязательное JSON-тело содержит только
`focusTopic` (тема) и `keepLastN` (сохранить последние обмены); оба поля можно
опустить. Неизвестные поля возвращают 400. CLI и Telegram используют тот же
контракт. Имя навыка `bundles` обрабатывается обычным маршрутом содержимого
навыка; каталог бандлов читается через `/agent/bundles`.

### Инструкции именованного профиля

Профиль читает свой `SOUL.md` и инструкции из своего `workspace/`.
В рабочей папке порядок поиска такой: `AGENTS.md`, `agents.md`,
`CLAUDE.md`, `claude.md`, `.cursorrules`. Используется первый непустой
файл. `AGENTS.override.md` уточняет проектные инструкции. Правила роли Base
имеют приоритет над настройками профиля, а профиль задаёт рамки для проектных
инструкций.

Авторизованный `GET /p/{profile}/v1/capabilities` показывает ревизию
профиля и доступные в API инструменты. Для подключённой роли Base ответ также
содержит имя роли, SHA-256 манифеста и инструкции, список включённых
навыков Base. Сведения берутся из той же проверенной конфигурации, что
используется при приёме запуска.

`GET /p/{profile}/v1/runtime` также возвращает `application_resources` с
загрузкой CPU процесса в процентах и размером занятой и максимальной кучи JVM
в байтах. Эти показатели относятся к общему приложению Java Agent и доступны
при остановленном профиле. Если JVM не сообщает загрузку или предел кучи,
соответствующее поле равно `null`.

Инструмент `project_workflow` подключается в `platform_toolsets.api_server`
конкретного профиля. Установка задаёт `AGENT_WORKFLOW_BASE_URL`. В `.env`
профиля указываются `PROJECT_WORKFLOW_NAMESPACE_ID` и
`PROJECT_WORKFLOW_API_TOKEN` службы этого агента. Для вызова требуется
именованный нативный запуск Fleet с `workflow_task`, ключом идемпотентности
и закреплённой ревизией. Доступ к назначению и повтор отчёта проверяет Workflow
через существующий протокол `configured-cli-v1`. Fleet сверяет ключ с Auth
через `GET /p/{profile}/v1/runtime/workflow-identity`. Установка задаёт
адрес интроспекции в `AGENT_CENTRAL_AUTH_PERSONAL_TOKEN_URI`.
Ответ содержит подтверждённую учётную запись агента, namespace, адрес
Workflow и проверенную ревизию профиля.

Инструмент Tracker подключается именем `tracker` в
`platform_toolsets.api_server` профиля. Установка задаёт
`AGENT_TRACKER_BASE_URL` как HTTP(S) origin Tracker, а `.env` профиля
содержит `TASKTRACKER_TOKEN`. Служебный ключ имеет права
`task-tracker:read` и `task-tracker:write` и принадлежит той же учётной записи,
что и ключ Workflow. Fleet добавляет `tracker_task` из сохранённого назначения.
Инструмент читает контекст, lifecycle, исходное задание PM, вопросы, требования,
подтверждение и страницы обсуждения назначенной задачи. Для старта стадии он
берёт исходный идентификатор исполнения
и актуальный fence из Tracker. После потери ответа `start_receipt` читает
квитанцию по тому же ключу.

Операция `publish_requirements` сохраняет полный документ требований в текущем
PM Draft. Для новой редакции передаются исходная версия и ключ операции.
Владелец подтверждает конкретную редакцию в Tracker, а агент читает его
квитанцию через `confirmation`.

Операция `comment` публикует комментарий от текущего назначения.
Операция `propose_result` передаёт принятый Workflow receipt и типизированный
результат с ключом `delivery-result:<assignment_id>`. Tracker проверяет
полномочия, квитанции и допустимость перехода. Для завершения PM Draft
`complete_draft` использует подтверждённую редакцию требований из Tracker,
namespace профиля и принятый результат Workflow. При потере ответа читать
`comment_receipt`, `result_receipt` или `completion_receipt` для исходной операции.

Инструмент `forge` включается через `platform_toolsets.api_server` профиля вместе с
`tracker` и `project_workflow`. Установке задать `AGENT_FORGE_BASE_URL` с HTTP(S)
origin Forge и `AGENT_FORGE_INSTANCE_ID` с UUID этой установки. В `.env` каждого
профиля хранится свой `CICD_API_TOKEN`. Учётная запись токена должна совпадать
с учётной записью Tracker и Workflow и иметь право `ci-cd:read`.

Инструмент читает назначенный репозиторий, дерево, содержимое файла и текущую
рабочую сессию. Tracker подтверждает привязку задачи к репозиторию и Forge.
Запрос к рабочей сессии сверяется с квитанцией открытия по назначению Fleet.
Профиль может выбрать базовую ветку или ветку своей задачи в пределах стадии.

Для подключения роли Base укажи в `config.yaml` профиля:

```yaml
instructions:
  base_role: developer
```

В конфигурации приложения задай `AGENT_PROFILE_BASE_INSTRUCTIONS_DIR`
как абсолютный путь к каталогу `agent-skills` закреплённой ревизии Base.
Монтируй каталог только для чтения. Укажи SHA-256 `manifest.json` с
нормализованными LF через `AGENT_PROFILE_BASE_INSTRUCTIONS_MANIFEST_SHA256`.
При загрузке Java Agent сверяет манифест, инструкцию и навыки выбранной
роли. Профиль без `base_role` не загружает материалы Base. Общие навыки
берутся из `physicalSkills` роли. Манифест v1 закрепляет `SKILL.md` и
предоставляет его только на чтение. Локальные навыки и их дополнительные
файлы хранятся в `skills/` профиля. `skills.disabled` отключает навыки
в выбранном профиле.

Выбор инструментов именованного профиля задаётся в том же файле:

```yaml
platform_toolsets:
  api_server: [file, skills, memory]
```

Отсутствующий список оставляет инструменты платформы выключенными. Набор
для профиля ограничен инструментами с подтверждённой границей доступа.
Встроенные файловые команды работают внутри `workspace/` профиля.

В `config.yaml` можно задать `max_concurrent_runs` для конкретного
профиля. `/v1/runs` и `/v1/responses` используют один счётчик в пределах
этого профиля. При отсутствии поля применяется значение
`AGENT_API_MAX_CONCURRENT_RUNS` отдельно к каждому профилю. Значение
`0` отключает ограничение для профиля.

### Multi-user и аутентификация

Общий вход SDLC включается явно через `agent.central-auth.enabled=true`:
используется bearer собственного Auth, действующая сессия и owner scope без
fallback на global key. Настройки и ограничения — [общая авторизация](docs/central-auth.md).
Ниже описан standalone-режим при выключенном общем входе.

MCP OAuth хранит credential по паре «профиль — подключение». Чтение и обновление
токена разрешены только при совпадении сохранённого issuer с origin текущего
HTTP(S) token endpoint. Неизвестный или изменившийся issuer требует повторной
OAuth-авторизации; отправки токена для автоматической перепривязки нет.

Общая лента событий через HTTP и WebSocket доступна только администраторам.
Pub-канал привязан к создавшему его пользователю и профилю: другой пользователь
не может читать, публиковать, удалить или заново занять этот канал.

- **Global key** (`agent.security.api-key`, env `API_SERVER_KEY`) — админ-доступ; когда пуст — auth выключен (dev-режим).
- **Per-user ключи** (`agk_…`) выдаются админом через `/api/v1/admin/users/{id}/keys`, хранится только SHA-256 fingerprint. Держатель ключа получает свою userId-область: сессии, память, cron, чекпойнты, usage; приватные скиллы других юзеров недоступны.
- **CLI**: для `/suggestions` используйте личный ключ через `CLI_API_KEY`. В локальном Compose он задаётся отдельно от ключа Telegram. При запуске без авторизации CLI работает от локального пользователя.
- **Telegram**: если задан `TELEGRAM_BOT_TOKEN`, настройте общий ключ `AGENT_SECURITY_API_KEY` у backend и тот же ключ через `BOT_BACKEND_API_KEY` у бота. Ключ Telegram не передаётся в CLI.
- Порядок включения: задать `API_SERVER_KEY` → создать админа/юзеров через REST (глобальным ключом) → выдать per-user ключи → раздать юзерам.

### Доступ пользователей Telegram-бота

Доступ задаётся только списком числовых **Telegram user ID** в `BOT_ALLOWED_USER_IDS`; это не ID чата и не username. Пустой список запрещает доступ всем. Для добавления или удаления измените список через запятую, сохранив ID остальных пользователей:

```dotenv
BOT_ALLOWED_USER_IDS=123456789,987654321
```

Пример ID условный. На systemd-установке отредактируйте environment-файл, указанный в `EnvironmentFile` сервиса `java-agent-bot.service`, и перезапустите только бот:

```bash
sudo systemctl restart java-agent-bot.service
sudo systemctl is-active java-agent-bot.service
```

Для Docker Compose измените значение в используемом env-файле и пересоздайте сервис бота командой `docker compose --env-file <env-файл> -f <compose-файл> up -d --no-deps --force-recreate <сервис-бота>`; обычный `restart` не обновляет переменные контейнера. Список читается при запуске, поэтому изменения не действуют до перезапуска или пересоздания. Проверяйте доступ с разрешённого и удалённого аккаунтов; статус процесса сам по себе проверку доступа не заменяет. Эти настройки не управляют доступом к backend API.

<a name="cli"></a>

## 🖥️ CLI

Build jars:

```bash
./gradlew :backend:bootJar :telegram-bot:bootJar :cli:bootJar
```

Run backend:

```bash
cd backend
java -jar build/libs/java-agent-backend-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=dev \
  --server.port=8090
```

Run a NoOp backend без LLM/PostgreSQL:

```bash
cd backend
java -jar build/libs/java-agent-backend-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=noop \
  --server.port=8090
```

Run CLI:

```bash
cd cli
java -jar build/libs/cli-0.0.1-SNAPSHOT.jar --backend.url=http://localhost:8090
```

Чтобы открыть именованный профиль, запустите CLI с `--profile` или задайте `CLI_PROFILE`:

```bash
java -jar cli/build/libs/cli-0.0.1-SNAPSHOT.jar --backend.url=http://localhost:8090 --profile=review
```

Модель, инструкции и инструменты берутся из конфигурации профиля на сервере.
CLI хранит активную сессию, историю ввода и квитанции запусков в
`~/.java-agent-cli/profiles/<profile>/`. `/resume <id>` проверяет принадлежность
сессии. `/wait` восстанавливает результат принятого запуска, `/retry` повторяет
приём с исходным ключом. `/help all` показывает доступные команды.

Streaming smoke:

```bash
curl -N -X POST http://localhost:8090/api/v1/agent/chat/stream \
  -H "Content-Type: application/json" \
  -d '{"message":"Привет"}'
```

OpenAI-compatible smoke:

```bash
curl -s -X POST http://localhost:8090/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"model":"kimi-k2.6","messages":[{"role":"user","content":"hi"}]}'
```

Для /v1/chat/completions и /v1/responses поле tools только сужает серверный
список из agent.api.chat-completion-toolsets. Описания и схемы берутся из
реестра сервера; клиент не может добавить инструмент или переопределить его.
Явный пустой список отключает инструменты для запроса. Неизвестные имена и
неподдерживаемые типы инструментов дают HTTP 400 до обращения к модели. Если модель
запросит инструмент вне выбранного списка, Chat API завершит запрос с HTTP 502,
не выполняя этот инструмент. SSE-работники и executor инструментов сохраняют
пользователя и исходное подтверждение доступа вызывающего.

CLI — отдельный Spring Boot модуль, не зависит от backend-кода и общается с ним через REST: REPL со slash-командами (`/new`, `/status`, `/compress`, `/undo`, `/checkpoint`, `/rollback`, `/memory`, `/skills`, `/help` и др.), SSE streaming и JLine autocomplete.

В CLI и Telegram-боте `/help` показывает короткий старт и основные доступные
команды. `/help all` открывает полный каталог; существующие aliases продолжают
работать. Неизвестный аргумент справки объясняет эти два варианта. Справка
формируется локально из registry и не вызывает AI-провайдера.

## 🏗️ Architecture

```mermaid
flowchart TD
    Client[REST/SSE clients] --> Backend[Spring Boot backend]
    OpenAI[OpenAI-compatible clients] --> Backend
    CLI[CLI REPL] --> Backend
    Bot[Telegram bot] --> Backend
    Backend --> Runtime[Agent runtime]
    Runtime --> Tools[Tool registry]
    Runtime --> Context[Context + memory]
    Runtime --> Model[LLM providers]
    Tools --> MCP[MCP clients/servers]
    Runtime --> DB[(PostgreSQL)]
    Bot --> Telegram[Telegram API]
```

### Карта проекта

```text
java-agent/
├── backend/       # REST API, agent runtime, tools, MCP, persistence
├── telegram-bot/  # Telegram gateway, command handlers, streaming, media
├── cli/           # standalone REPL и REST client
├── shared/        # общие REST DTO и client helpers
├── e2e/           # декларативные HTTP и CLI сценарные наборы
├── docs/          # архитектура, parity, hardening и operational документация
└── scripts/       # детерминированные локальные проверки
```

<a name="boundaries"></a>

## 🧱 Boundaries

- Production deployment обязан предоставить реальные model credentials, DB credentials, API keys и настройки secret redaction.
- Browser, file, terminal и network tools требуют явной operational policy до exposures за пределами trusted environments.
- `server.shutdown: immediate` сохраняет режим завершения, выбранный при работе со Spring Boot 4.1.
- Actuator readiness проверяет БД; LLM, browser и MCP availability — отдельные operational concerns и readiness не блокируют.
- Java/Gradle артефакты упаковываются с proprietary license metadata; сторонние зависимости остаются под своими лицензиями.

<a name="quality"></a>

## 🛡️ Quality Bar

| Проверка | Команда |
|---|---|
| Full local evidence | `python3 scripts/release_verify.py` |
| Module tests | `./gradlew :backend:test :telegram-bot:test :cli:test --no-daemon` |
| Slow PostgreSQL integration | `./gradlew :backend:slowTest --no-daemon` |
| Coverage reports | `./gradlew :backend:jacocoTestReport :telegram-bot:jacocoTestReport --no-daemon` |
| Docs & test-standard ratchet | `python3 scripts/check_docs_standard.py` (baseline: `docs/standards/coverage-baseline.json`) |
| Ratchet + coverage floors | `python3 scripts/check_docs_standard.py --check-coverage` |
| Local Docker E2E | `./scripts/e2e-docker-compose-test.sh` |
| README invariants | `python3 ../services-base/scripts/verify_readme.py --root .` |
| Compose bot/backend auth wiring | `python3 scripts/check-compose-backend-auth.py` |

`release_verify.py` фиксирует pass/fail/not-run gates, точные счётчики тестов, JaCoCo-метрики и консервативный endpoint-reference inventory в `build/release-verification.json`. HTTP и CLI E2E опциональны: им нужен живой локальный backend; Docker E2E опционален, потому что поднимает изолированный стек.

### Стандарт документации и тестов

Usage записывается через `UsagePersistenceService`: блокировка строки сессии и
insert выполняются в одной транзакции. Если удаление завершилось первым,
запись пропускается; если первой записалась usage, последующее удаление
очищает её через существующий `ON DELETE CASCADE`. JVM mutex не заменяет
эту гарантию: Spring завершает транзакцию после возврата сервисного метода.

Mid-turn batches также проверяют и блокируют сессию внутри транзакции записи.
Если удаление завершилось первым, batch считается flushed, чтобы следующий
tool batch не повторял запись в удалённую сессию. Проверка снаружи транзакции
не защищает от удаления, включая вызов prune во внешней транзакции.

Обычная запись user/turn messages также блокирует сессию один раз на всю
транзакцию. Streaming auto-title вызывается после successful commit и
освобождения mutex; при ошибке сохранения transcript генерация title пропускается.

OpenAI-compatible history/turn, runtime incoming/batch, streaming, compression
и cron mirror используют тот же parent WRITE lock внутри транзакции записи.
Compression snapshot и immutable watermark хранятся в текущем вызове:
параллельная compression другой сессии не меняет набор исходных message IDs.

CI проверяет обе очередности usage и всех перечисленных transcript writers,
порядок блокировок compression/delete и границы title на PostgreSQL командой
`./gradlew :backend:slowTest --tests 'com.azhukov.agent.service.*PersistenceConcurrencyTest' --no-daemon`.
Для локальной проверки задать `USAGE_PERSISTENCE_TEST_JDBC_URL`,
`USAGE_PERSISTENCE_TEST_DB_USER`, `USAGE_PERSISTENCE_TEST_DB_PASSWORD`
отдельной QA базы; без URL тест использует H2. Тест создаёт и удаляет только
собственную уникальную schema. Локальный PostgreSQL запускать через временный
Compose project по правилам Base [LOCAL_GROUPS.md](../services-base/deploy/LOCAL_GROUPS.md).

Действует для всего кода: [docs/standards/documentation.md](docs/standards/documentation.md) (краткая версия — в [AGENTS.md](AGENTS.md)). Суть:

- Javadoc на классах ≥50 строк и кросс-пакетных контрактах; без воды («responsible for», «utility class» — линтер отклоняет).
- `@AgentTool.description` — контракт для LLM, не подпись.
- Каждый багфикс — regression-тест; каждая backend refuse-ветка — lane в бот-классификаторе ошибок; enum-сравнения провайдер-мета — оба регистра.
- Ratchet в CI (job `docs`): нарушения документации и LINE-покрытие не могут деградировать ниже baseline (`docs/standards/coverage-baseline.json`); baseline растёт только вместе с тестами.

GitHub Actions прогоняет README-evidence, docs-ratchet, tests, bootJar build и Markdown/YAML lint; Docker Compose E2E и smoke запускаются локально по необходимости.

### Проверки без неявного долгого прогона

Обычные `test`, `check` и coverage используют быстрый набор. Долгие интеграционные
проверки и реальные ожидания retry/timeout сохраняются в `slowTest` и запускаются
только вручную: `./gradlew :backend:slowTest` либо через GitHub Actions
`Manual slow integration`. В release verifier для этого нужен явный `--run-slow`;
по умолчанию этап отмечается `NOT_RUN`. Live/E2E также требуют явного запуска.

Для быстрого backend-набора зафиксирован измеренный coverage baseline 79,05%;
прежний общий порог 79,38% сохранён в ручном `fullCheck`. Порог bot остаётся
82,47%. Отчёты разделены: быстрый coverage не читает старый `slowTest.exec`.

## 📚 Документы

- [AGENTS.md](AGENTS.md) — канонический development guide и текущие факты проекта.
- [docs/standards/documentation.md](docs/standards/documentation.md) — действующий стандарт документации и тестов (ratchet, baseline).
- [docs/README.md](docs/README.md) — обзор документации.
- [docs/01-scope.md](docs/01-scope.md), [docs/02-core-architecture.md](docs/02-core-architecture.md), [docs/03-dependency-map.md](docs/03-dependency-map.md) — scope и архитектура.
- [C4 Context и Container](docs/architecture/c4-model.md) — границы Java Agent и связь с Fleet.
- [docs/09-builtin-tools.md](docs/09-builtin-tools.md) — built-in tools.
- [docs/10-production-readiness.md](docs/10-production-readiness.md), [backend/docs/13-production-hardening.md](backend/docs/13-production-hardening.md) — hardening notes.
- [backend/docs/11-chromium.md](backend/docs/11-chromium.md), [backend/docs/12-streaming.md](backend/docs/12-streaming.md) — browser и streaming детали.
- [backend/docs/conventions.md](backend/docs/conventions.md) — Lombok, records и MapStruct конвенции.
- [e2e/README.md](e2e/README.md) — карта исполненных сценариев и ограничения evidence.

<a name="license"></a>

## 🔒 License

Proprietary source-available. Not open source.

Viewing/evaluation only.

Commercial, production, resale, redistribution, SaaS/hosting use require written license from FerrPOINT. См. [LICENSE](LICENSE), [NOTICE](NOTICE) и [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Разработка UI со справочником Base

[Порядок для разработчика и ИИ](https://github.com/FerrPOINT/services-base/blob/ae2b41291eee5af752daff89f760fba5aff41783/base-modules/ui/reference/guides/agent.md): версия UI → check → поиск/карточка
→ один пример → интеграция → проверка поведения.
Применять при разработке web UI; Java/CLI/Telegram не требуют установки UI.
CLI читается прямо из явно выбранного Base checkout на Node 22.
Полный каталог и запуск Storybook/API для offline-поиска не нужны. Общие
компоненты и брендинг исправляются в Base, данные и правила остаются у продукта.
