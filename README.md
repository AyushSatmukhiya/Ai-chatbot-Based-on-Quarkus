# Quarkus AI Chatbot & User Authentication System

A decoupled, two-service backend application built with **Java 21** and **Quarkus** that integrates **Google Gemini (`gemini-3.5-flash-lite`)** and a local Large Language Model (**Ollama — Llama 3.2**) via **LangChain4j**, backed by **PostgreSQL** with **Hibernate ORM Panache** for user authentication, session-based multi-turn chat tracking, and structured AI response evaluation.

## Architecture & Services

| Service | Port | Database | Description |
| :--- | :--- | :--- | :--- |
| **User Management Service** | `8080` | `user_auth_db` (`app_users`) | Handles user registration, password hashing, login with expiring bearer tokens, manual logout, and token validation. |
| **AI Chatbot Service (`quarkus-ai-questionshoot`)** | `8081` | `ai_chat_history_db` (`chathistory`, `chat_sessions`, `chat_messages`) | Validates incoming bearer tokens via REST Client, tracks multi-turn conversations via session IDs with context history injection, invokes Gemini or local Ollama via LangChain4j, returns structured evaluation feedback, and persists per-user chat history. |

## Tech Stack

- **Language & Framework:** Java 21, Quarkus 4.x
- **AI & LLM Integration:** LangChain4j with **Google Gemini (`gemini-3.5-flash-lite`)** and **Local Ollama (`llama3.2:1b` on port `11434`)**
- **Inter-Service Communication:** Quarkus REST Client (`AuthClient` for cross-service token validation)
- **Data Modeling:** Java `record` DTOs (type-safe request/response payloads)
- **Database & ORM:** PostgreSQL 16, Hibernate ORM with Panache
- **Observability & Logging:** JBoss Logging (`LOG.infof` / `LOG.warnf`), File & Console Log Rotation (`logs/ai-chat-service.log`)
- **Testing:** Postman / REST Client

## Key Features

- **Cross-Service Bearer Token Authentication & Logout:** Protected endpoints on the AI service (`/api/chat/*`) require a valid `Authorization: Bearer <token>` header, verified against the User Management Service before processing prompts or querying history. Includes manual logout and token expiration handling.
- **Multi-Turn Session Context & History Injection:** Tracks user questions and follow-ups under unique numeric session IDs linked to the authenticated `userId` (`ChatSession`, `ChatMessage`, `ChatSessionRepository`). Previous conversation history from the database is injected into the prompt so follow-up questions maintain context accurately.
- **Dual LLM Support (Gemini & Local Ollama):** Supports switching between cloud-based **Google Gemini (`gemini-3.5-flash-lite`)** and locally hosted **Ollama (`llama3.2:1b`)** via LangChain4j configuration with timeout and output sanitization handling.
- **Structured AI Evaluation Feedback:** Evaluates user prompts and answers via `AssistantService.evaluate`, returning structured feedback containing **plus points**, **reasons for point deductions**, and an **`expectedResult`** (ideal answer).
- **Type-Safe Java `record` DTOs:** Uses Java `record` classes across both services for immutable, strongly typed API request/response contracts.
- **User-Isolated Persistent History & Cleanup:** Every prompt, session, and AI response is stored in PostgreSQL linked to the authenticated `userId` with timestamps, alongside endpoints to delete individual sessions and clear chat history.
- **Execution Metrics & File Logging:** Logs request validation warnings, LLM response generation latency (in milliseconds), and saved database record IDs to both console and rotating log files.

## Prerequisites & Startup Order

1. **PostgreSQL:** Ensure PostgreSQL is running and databases (`user_auth_db`, `ai_chat_history_db`) are created.
2. **LLM Provider:**
   - **Gemini:** Configure your Gemini API key and model (`gemini-3.5-flash-lite`) in `application.properties`.
   - **Ollama (Optional/Local):** Start Ollama locally (`http://localhost:11434`) with the `llama3.2:1b` model pulled (`ollama run llama3.2:1b`).
3. **User Management Service (`8080`):** Start using `./mvnw quarkus:dev` inside the `user-management-service` folder.
4. **AI Chatbot Service (`8081`):** Start using `./mvnw quarkus:dev` inside the `quarkus-ai-questionshoot` folder.
5. **Test Flow:** Register and login via port `8080` to receive a bearer token, then send prompts to `POST http://localhost:8081/api/chat/ask` with `Authorization: Bearer <token>`.