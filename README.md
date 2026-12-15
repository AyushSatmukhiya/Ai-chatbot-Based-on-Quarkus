\# Quarkus Local AI Chatbot \& User Authentication System



A decoupled, two-service backend application built with \*\*Java 21\*\* and \*\*Quarkus\*\* that integrates a local Large Language Model (\*\*Ollama — Llama 3.2\*\*) via \*\*LangChain4j\*\*, backed by \*\*PostgreSQL\*\* with \*\*Hibernate ORM Panache\*\* for user authentication and user-isolated persistent chat history.



\## Architecture \& Services



| Service | Port | Database | Description |

| :--- | :--- | :--- | :--- |

| \*\*User Management Service\*\* | `8080` | `user\_auth\_db` (`app\_users`) | Handles user registration, password hashing, login with expiring bearer tokens, and token validation. |

| \*\*AI Chatbot Service (`quarkus-ai-questionshoot`)\*\* | `8081` | `ai\_chat\_history\_db` (`chathistory`) | Validates incoming bearer tokens via REST Client, invokes local Ollama LLM via LangChain4j, sanitizes responses, and persists per-user chat history. |



\## Tech Stack



\- \*\*Language \& Framework:\*\* Java 21, Quarkus 4.x

\- \*\*AI \& LLM Integration:\*\* LangChain4j (`quarkus-langchain4j-ollama`), Local Ollama (`llama3.2:1b` on port `55000`)

\- \*\*Inter-Service Communication:\*\* Quarkus REST Client (`AuthClient` for cross-service token validation)

\- \*\*Database \& ORM:\*\* PostgreSQL 16, Hibernate ORM with Panache

\- \*\*Observability \& Logging:\*\* JBoss Logging (`LOG.infof` / `LOG.warnf`), File \& Console Log Rotation (`logs/ai-chat-service.log`)

\- \*\*Testing:\*\* Postman / REST Client



\## Key Features



\- \*\*Cross-Service Bearer Token Authentication:\*\* Protected endpoints on the AI service (`/api/chat/\*`) require a valid `Authorization: Bearer <token>` header, verified against the User Management Service before processing prompts or querying history.

\- \*\*User-Isolated Persistent Chat History:\*\* Every prompt and AI response is stored in PostgreSQL linked to the authenticated `userId` alongside timestamps, allowing users to retrieve or manage only their own conversation history.

\- \*\*Local Offline LLM Inference:\*\* Connects to a locally hosted Ollama instance (`llama3.2:1b`) with a configured `120s` timeout and plain-text output sanitization (stripping markdown and excess newlines before persistence).

\- \*\*Execution Metrics \& File Logging:\*\* Logs request validation warnings, LLM response generation latency (in milliseconds), and saved database record IDs to both console and rotating log files.



\## Prerequisites \& Startup Order



1\. \*\*PostgreSQL:\*\* Ensure PostgreSQL is running and databases for both services are created.

2\. \*\*Ollama:\*\* Start Ollama locally on port `55000` with the `llama3.2:1b` model pulled (`ollama run llama3.2:1b`).

3\. \*\*User Management Service (`8080`):\*\* Start using `./mvnw quarkus:dev` inside the `user-management-service` folder.

4\. \*\*AI Chatbot Service (`8081`):\*\* Start using `./mvnw quarkus:dev` inside the `quarkus-ai-questionshoot` folder.

5\. \*\*Test Flow:\*\* Register and login via port `8080` to get a bearer token, then send prompts to `POST http://localhost:8081/api/chat/ask` with `Authorization: Bearer <token>`.

