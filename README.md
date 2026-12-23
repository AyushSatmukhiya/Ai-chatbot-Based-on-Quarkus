# Quarkus AI Chatbot & User Authentication System

A decoupled, two-service backend application built with **Java 21** and **Quarkus 4.x** that integrates **Google Gemini (`gemini-3.5-flash-lite`)** and a local Large Language Model (**Ollama — `llama3.2:1b`**) via **LangChain4j**. Backed by **PostgreSQL** with **Hibernate ORM Panache**, it provides cross-service bearer token authentication, session-isolated live chat memory (`@MemoryId`), persistent conversation storage, and structured AI response evaluation.

---

## Table of Contents

- [Architecture & Services](#architecture--services)
- [Request Flow](#request-flow)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Key Features](#key-features)
- [Configuration & Environment Variables](#configuration--environment-variables)
- [Database Schema](#database-schema)
- [API Endpoints](#api-endpoints)
- [Prerequisites & Local Setup](#prerequisites--local-setup)
- [Testing the Flow](#testing-the-flow)
- [Logging & Observability](#logging--observability)
- [Security Best Practices](#security-best-practices)
- [Git Workflow & Pushing Changes](#git-workflow--pushing-changes)

---

## Architecture & Services

| Service | Port | Database | Responsibility |
| :--- | :--- | :--- | :--- |
| **`user-management-service`** | `8080` | `user_auth_db` | User registration, password hashing, login with expiring 36-character UUID bearer tokens, manual logout, token validation, and centralized exception handling. |
| **`quarkus-ai-questionshoot`** | `8081` | `ai_chat_history_db` | Validates bearer tokens via REST Client, maintains live per-session context via `@MemoryId`, invokes Google Gemini or local Ollama, parses structured evaluation JSON via `ObjectMapper`, and persists per-user sessions and messages. |

---

## Request Flow

```text
Client (Postman / Frontend)
        │
        ├──► POST http://localhost:8080/api/auth/register   (Create account)
        ├──► POST http://localhost:8080/api/auth/login      (Receive 36-char UUID Bearer Token)
        │
        └──► POST http://localhost:8081/api/chat/ask        (Header: Authorization: Bearer <token>)
                    │
                    ├──► 1. AuthClient calls :8080/api/auth/validate
                    ├──► 2. ChatMemoryConfig retrieves/creates 12-message window for @MemoryId (sessionId)
                    ├──► 3. AssistantService invokes Google Gemini (gemini-3.5-flash-lite) or Ollama (llama3.2:1b)
                    ├──► 4. ObjectMapper parses structured evaluation JSON (plus points, deductions, expectedResult)
                    └──► 5. ChatSession & ChatMessage persisted to PostgreSQL (ai_chat_history_db)
```

---

## Tech Stack

- **Language & Runtime:** Java 21
- **Framework:** Quarkus 4.x (`4.0.1`)
- **AI & LLM Integration:** LangChain4j (`quarkus-langchain4j-ai-gemini`, `quarkus-langchain4j-ollama`)
- **LLM Models Supported:** Google Gemini (`gemini-3.5-flash-lite`) & Local Ollama (`llama3.2:1b`)
- **Conversation Memory:** LangChain4j `@MemoryId` + `MessageWindowChatMemory` (`ConcurrentHashMap`, 12-message sliding window)
- **Inter-Service Communication:** Quarkus REST Client (`AuthClient`)
- **Database & ORM:** PostgreSQL 16, Hibernate ORM with Panache
- **Serialization & DTOs:** Java `record` DTOs, Jackson `ObjectMapper`
- **Exception Handling:** Centralized `@ServerExceptionMapper` (`GlobalExceptionHandler`) in both services
- **Logging:** JBoss Logging (`INFO` / `DEBUG`) with console & rotating file logs (`logs/ai-chat-service.log`)
- **Build & Testing:** Maven Wrapper (`./mvnw`), Postman / REST Client

---

## Project Structure

```text
Ai-integration(ollama) backend/
├── user-management-service/
│   └── src/main/
│       ├── java/org/ayush/
│       │   ├── AuthResource.java           # Register, login, logout, and token validation endpoints
│       │   ├── User.java                   # Panache entity for app_users
│       │   └── GlobalExceptionHandler.java # Centralized exception mapping
│       └── resources/
│           └── application.properties      # Port 8080 & user_auth_db config
│
├── quarkus-ai-questionshoot/
│   └── src/main/
│       ├── java/com/ayush/
│       │   ├── AssistantService.java       # LangChain4j AI service (@MemoryId & evaluate method)
│       │   ├── AuthClient.java             # REST Client calling user-management-service (:8080)
│       │   ├── ChatMemoryConfig.java       # @ApplicationScoped 12-message sliding-window memory provider
│       │   ├── ChatMessage.java            # Entity storing individual user/AI messages
│       │   ├── ChatSession.java            # Entity grouping messages under a session ID
│       │   ├── ChatSessionRepository.java  # Panache repository for session queries
│       │   ├── ChatResource.java           # Protected chat & session management endpoints
│       │   └── GlobalExceptionHandler.java # Centralized exception mapping
│       └── resources/
│           └── application.properties      # Port 8081, Gemini/Ollama, logging & DB config
│
└── README.md
```

*(The legacy `ChatHistory` entity and `ChatHistoryRepository` have been replaced by the normalized `ChatSession` and `ChatMessage` design.)*

---

## Key Features

- **Cross-Service Bearer Token Authentication & Logout:** Protected endpoints on the AI service (`/api/chat/*`) require a valid `Authorization: Bearer <token>` header, verified against `user-management-service` before invoking the LLM or accessing history. Includes username normalization, expiring UUID tokens, and manual logout.
- **Session-Isolated Live Context Memory (`@MemoryId`):** Uses an `@ApplicationScoped` `ChatMemoryConfig` backed by a thread-safe `ConcurrentHashMap` and `MessageWindowChatMemory` (12-message sliding window per session ID) so multi-turn follow-ups retain context accurately while keeping different users and sessions isolated.
- **Normalized Persistent Chat History:** Stores all conversations in PostgreSQL across `chat_sessions` and `chat_messages` linked to the authenticated `userId`, with cascade deletion and orphan removal support.
- **Structured AI Evaluation Feedback:** Evaluates prompts and user answers via `AssistantService.evaluate` and safely parses raw JSON strings using Jackson `ObjectMapper` to return:
  - **Plus points** (what was answered well)
  - **Deduction reasons** (what was missing or incorrect)
  - **`expectedResult`** (the ideal answer)
- **Dual LLM Support (Gemini & Local Ollama):** Easily switch between cloud-based **Google Gemini (`gemini-3.5-flash-lite`)** and offline **Ollama (`llama3.2:1b`)** through `application.properties`.
- **Type-Safe Java `record` DTOs:** Uses immutable Java `record` classes across both services for clean, strongly typed API request/response contracts.
- **Centralized Error Handling:** `GlobalExceptionHandler` (`@ServerExceptionMapper`) ensures consistent HTTP status codes and clean JSON error messages in both microservices.
- **Rotating File & Console Logging:** Captures request/response payloads, validation warnings, LLM latency (in milliseconds), and saved DB record IDs with automatic log file rotation (`10M` max size, 3 backup files).

---

## Configuration & Environment Variables

### `quarkus-ai-questionshoot/src/main/resources/application.properties`

```properties
# Google Gemini Configuration
quarkus.langchain4j.ai.gemini.api-key=${GEMINI_API_KEY}
quarkus.langchain4j.ai.gemini.chat-model.model-id=gemini-3.5-flash-lite
quarkus.langchain4j.ai.gemini.chat-model.temperature=0.2
quarkus.langchain4j.ai.gemini.log-requests=true
quarkus.langchain4j.ai.gemini.log-responses=true

quarkus.datasource.devservices.enabled=false

# Logging
quarkus.log.level=INFO
quarkus.log.category."com.ayush".level=DEBUG
quarkus.log.file.enabled=true
quarkus.log.file.path=logs/ai-chat-service.log
quarkus.log.file.level=DEBUG
quarkus.log.file.rotation.max-file-size=10M
quarkus.log.file.rotation.max-backup-index=3

# Server & Auth Service Client
quarkus.http.port=8081
quarkus.rest-client.auth-service.url=http://localhost:8080

# PostgreSQL Configuration
quarkus.datasource.db-kind=postgresql
quarkus.datasource.username=postgres
quarkus.datasource.password=1234
quarkus.datasource.jdbc.url=jdbc:postgresql://localhost:5432/ai_chat_history_db

# Schema Management & SQL Logs
quarkus.hibernate-orm.schema-management.strategy=drop-and-create
quarkus.hibernate-orm.log.sql=true
```

> **Note:** `schema-management.strategy=drop-and-create` resets tables on every restart. Switch it to `update` or `validate` when you want chat history and users to persist across restarts.

---

## Database Schema

### `user_auth_db` (`user-management-service`)
- **`app_users`**: Stores registered users, username, hashed password, active bearer token (`36-char UUID`), and token expiration timestamp.

### `ai_chat_history_db` (`quarkus-ai-questionshoot`)
- **`chat_sessions`**: Stores unique numeric session IDs linked to the authenticated `userId` and creation timestamps.
- **`chat_messages`**: Stores individual prompts, AI responses, and timestamps mapped to a parent `ChatSession` (one-to-many with cascade delete and orphan removal).

---

## API Endpoints

### 1. User Management Service (`http://localhost:8080`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | Register a new user account. |
| `POST` | `/api/auth/login` | Public | Authenticate user and receive an expiring bearer token. |
| `GET` | `/api/auth/validate` | Bearer | Internal endpoint used by `AuthClient` to validate tokens and return `userId`. |
| `POST` | `/api/auth/logout` | Bearer | Manually invalidate the current user's bearer token. |

### 2. AI Chatbot Service (`http://localhost:8081`)

| Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/chat/ask` | Bearer | Send a prompt (with optional `sessionId` for multi-turn context) and receive the AI response or structured evaluation. |
| `GET` | `/api/chat/history` | Bearer | Fetch conversation history isolated to the authenticated user. |
| `DELETE` | `/api/chat/session/{sessionId}` | Bearer | Delete a specific chat session and its associated messages. |

---

## Prerequisites & Local Setup

### 1. Create PostgreSQL Databases
Ensure PostgreSQL is running on `localhost:5432`, then create both databases:
```sql
CREATE DATABASE user_auth_db;
CREATE DATABASE ai_chat_history_db;
```

### 2. Configure Your LLM Provider
- **Option A — Google Gemini (Cloud):** Export your API key in the terminal before starting the AI service:
  ```bash
  export GEMINI_API_KEY="your-actual-gemini-api-key"
  ```
- **Option B — Ollama (Local Offline):** Start Ollama locally with the model pulled:
  ```bash
  ollama run llama3.2:1b
  ```
  *(Default Ollama endpoint is `http://localhost:11434`; update `application.properties` if running on a custom port such as `55000`.)*

### 3. Start `user-management-service` (Port `8080`)
```bash
cd user-management-service
./mvnw quarkus:dev
```

### 4. Start `quarkus-ai-questionshoot` (Port `8081`)
Open a second terminal (with `GEMINI_API_KEY` exported if using Gemini):
```bash
cd quarkus-ai-questionshoot
./mvnw quarkus:dev
```

---

## Testing the Flow

1. Register a user via `POST http://localhost:8080/api/auth/register`.
2. Log in via `POST http://localhost:8080/api/auth/login` and copy the returned bearer token.
3. Call `POST http://localhost:8081/api/chat/ask` with header `Authorization: Bearer <your-token>`.
4. Pass the returned `sessionId` on subsequent requests to continue the conversation with live 12-message context memory.
5. Verify persisted records via `GET http://localhost:8081/api/chat/history` or clean up a session via `DELETE http://localhost:8081/api/chat/session/{sessionId}`.

---

## Logging & Observability

- **Console & File Logs:** Logs are written to both stdout and `logs/ai-chat-service.log`.
- **Log Levels:** Root level set to `INFO`; application package (`com.ayush`) and file logs set to `DEBUG`.
- **Rotation Policy:** Max file size `10M` with up to `3` rotated backup files.
- **SQL & LLM Debugging:** `hibernate-orm.log.sql=true`, `gemini.log-requests=true`, and `gemini.log-responses=true` are enabled for local debugging.

---

## Security Best Practices

- **Never commit API keys:** Always keep `quarkus.langchain4j.ai.gemini.api-key=${GEMINI_API_KEY}` in `application.properties` and supply the actual key via environment variables. GitHub Push Protection blocks pushes containing hardcoded secrets.
- **Token Hygiene:** Rotate any API key immediately if it is accidentally logged, shared, or committed to Git history.
- **GitHub Authentication:** When pushing via HTTPS, use a **Personal Access Token (PAT)** with the `repo` scope instead of your account password.

---

## Git Workflow & Pushing Changes

```bash
cd "/home/ayush/Backup-ubuntu/Ai-integration(ollama) backend"
git status
git add .
git commit -m "Update README and latest Quarkus AI & Auth changes"
git push origin main
```

- When prompted for **Username**, enter `AyushSatmukhiya`.
- When prompted for **Password**, paste your GitHub **Personal Access Token (PAT)**.
