package com.ayush;

import java.time.LocalDateTime;
import java.util.List;

import org.eclipse.microprofile.openapi.annotations.enums.SecuritySchemeType;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.security.SecurityScheme;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@SecurityScheme(
    securitySchemeName = "BearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "UUID"
)
@SecurityRequirement(name = "BearerAuth")
@Path("/api/chat")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ChatResource {

    private static final Logger LOG = Logger.getLogger(ChatResource.class);

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Inject
    AssistantService assistant;

    @Inject
    ChatSessionRepository sessionRepository;

    @Inject
    @RestClient
    AuthClient authClient;

    public record AskRequest(
            @NotBlank(message = "Question is required")
            String question,

            @NotBlank(message = "Assumed answer is required")
            String assumedAnswer
    ) {}

    public record MessageResponse(String message) {}

    public record AskResponse(
            int scoreOutOf10,
            String feedback,
            String expectedResult
    ) {}

    public record ChatEntryResponse(
            int questionNumber,
            String sessionId,
            String question,
            String assumedAnswer,
            int scoreOutOf10,
            String feedback,
            String expectedResult,
            LocalDateTime askedAt
    ) {}

    public record SessionDetailResponse(
            String sessionId,
            Long userId,
            String username,
            LocalDateTime sessionStartedAt,
            List<ChatEntryResponse> messages
    ) {}

    private String cleanText(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("\\s+", " ").trim();
    }

    private AuthClient.ValidationResponse validateUser(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new WebApplicationException("Authorization Bearer token is missing", Response.Status.UNAUTHORIZED);
        }
        try {
            AuthClient.ValidationResponse user = authClient.validate(authHeader);
            if (user == null || user.userId() == null || user.sessionId() == null) {
                throw new WebApplicationException("Invalid session or token", Response.Status.UNAUTHORIZED);
            }
            return user;
        } catch (WebApplicationException e) {
            int code = e.getResponse() != null ? e.getResponse().getStatus() : 401;
            if (code == 401) {
                throw new WebApplicationException("Invalid or expired token", Response.Status.UNAUTHORIZED);
            }
            throw e;
        }
    }

    private ChatEntryResponse toEntryResponse(ChatMessage msg) {
        return new ChatEntryResponse(
                msg.questionNumber,
                msg.session.sessionId,
                msg.question,
                msg.assumedAnswer,
                msg.scoreOutOf10,
                msg.feedback,
                msg.expectedResult,
                msg.askedAt
        );
    }

    private SessionDetailResponse toSessionResponse(ChatSession session) {
        List<ChatEntryResponse> entryList = session.messages.stream()
                .map(this::toEntryResponse)
                .toList();
        return new SessionDetailResponse(
                session.sessionId,
                session.userId,
                session.username,
                session.startedAt,
                entryList
        );
    }

    @POST
    @Path("/ask")
    @Transactional
    public Response askAndEvaluate(
            @HeaderParam("Authorization") String authHeader,
            @Valid AskRequest req) {

        AuthClient.ValidationResponse user = validateUser(authHeader);

        String cleanQuestion = req.question().trim();
        String cleanAssumed = req.assumedAnswer().trim();

        // 1. Pehle DB se session load/create karo taaki chat history save ho sake
        ChatSession session = sessionRepository.findById(user.sessionId());
        if (session == null) {
            session = new ChatSession();
            session.sessionId = user.sessionId();
            session.userId = user.userId();
            session.username = user.username();
            session.startedAt = user.sessionStartedAt() != null
                    ? user.sessionStartedAt()
                    : LocalDateTime.now();
            sessionRepository.persist(session);
        }

        // 2. Manual historyBuilder hata diya — ab @MemoryId sliding window khud handle karega
        // 3. String return hoga taaki @UserMessage bilkul clean rahe
        LOG.infof("Evaluating for userId=%d, sessionId=%s", user.userId(), user.sessionId());
        String rawResponse = assistant.evaluate(
                user.sessionId(),
                cleanQuestion,
                cleanAssumed
        );

        String cleanedJson = rawResponse != null
        ? rawResponse
            .replace("```json", "")
            .replace("```", "")
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
        : "";

        AssistantService.EvaluationResult eval;
        try {
            eval = objectMapper.readValue(cleanedJson, AssistantService.EvaluationResult.class);
        } catch (Exception e) {
            LOG.errorf("Failed to parse AI JSON response: %s", rawResponse);
            throw new WebApplicationException(
                    "Invalid JSON returned by AI model",
                    Response.Status.INTERNAL_SERVER_ERROR
            );
        }

        // 4. \n, \t aur extra spaces saaf karke DB me save karo
        ChatMessage message = new ChatMessage();
        message.session = session;
        message.questionNumber = session.messages.size() + 1;
        message.question = cleanQuestion;
        message.assumedAnswer = cleanAssumed;
        message.scoreOutOf10 = eval.scoreOutOf10() != null ? eval.scoreOutOf10() : 0;
        message.feedback = eval.feedback() != null
                ? cleanText(eval.feedback())
                : "Evaluation feedback unavailable.";
        message.expectedResult = eval.expectedResult() != null
                ? cleanText(eval.expectedResult())
                : "";
        session.messages.add(message);

        sessionRepository.flush();

        return Response.status(Response.Status.CREATED)
                .entity(new AskResponse(
                        message.scoreOutOf10,
                        message.feedback,
                        message.expectedResult
                ))
                .build();
    }

    @GET
    @Path("/sessions")
    public List<SessionDetailResponse> getAllSessions(@HeaderParam("Authorization") String authHeader) {
        AuthClient.ValidationResponse user = validateUser(authHeader);
        return sessionRepository.findAllByUserNewestFirst(user.userId()).stream()
                .map(this::toSessionResponse)
                .toList();
    }

    @GET
    @Path("/sessions/current")
    public Response getCurrentSession(@HeaderParam("Authorization") String authHeader) {
        AuthClient.ValidationResponse user = validateUser(authHeader);
        ChatSession session = sessionRepository.findBySessionIdAndUser(user.sessionId(), user.userId());
        if (session == null) {
            throw new WebApplicationException("No questions asked in current session yet", Response.Status.NOT_FOUND);
        }
        return Response.ok(toSessionResponse(session)).build();
    }

    @GET
    @Path("/sessions/{sessionId}")
    public Response getSessionById(
            @HeaderParam("Authorization") String authHeader,
            @PathParam("sessionId") String sessionId) {

        AuthClient.ValidationResponse user = validateUser(authHeader);
        ChatSession session = sessionRepository.findBySessionIdAndUser(sessionId, user.userId());
        if (session == null) {
            throw new WebApplicationException("Session not found: " + sessionId, Response.Status.NOT_FOUND);
        }
        return Response.ok(toSessionResponse(session)).build();
    }

    @DELETE
    @Path("/sessions/{sessionId}")
    @Transactional
    public Response deleteSession(
            @HeaderParam("Authorization") String authHeader,
            @PathParam("sessionId") String sessionId) {

        AuthClient.ValidationResponse user = validateUser(authHeader);
        ChatSession session = sessionRepository.findBySessionIdAndUser(sessionId, user.userId());
        if (session == null) {
            throw new WebApplicationException("Session not found: " + sessionId, Response.Status.NOT_FOUND);
        }
        sessionRepository.delete(session);
        return Response.ok(new MessageResponse("Session deleted successfully")).build();
    }

    @DELETE
    @Path("/sessions")
    @Transactional
    public Response deleteAllSessions(@HeaderParam("Authorization") String authHeader) {
        AuthClient.ValidationResponse user = validateUser(authHeader);
        List<ChatSession> sessions = sessionRepository.findAllByUserNewestFirst(user.userId());
        if (sessions.isEmpty()) {
            throw new WebApplicationException("No sessions found to delete", Response.Status.NOT_FOUND);
        }
        sessions.forEach(sessionRepository::delete);
        return Response.ok(new MessageResponse("All chat history deleted successfully")).build();
    }

    @POST
    @Path("/sessions/{sessionId}/ask")
    @Transactional
    public Response askInExistingSession(
            @HeaderParam("Authorization") String authHeader,
            @PathParam("sessionId") String targetSessionId,
            @Valid AskRequest req) {

        AuthClient.ValidationResponse user = validateUser(authHeader);

        // 1. Check karo ki ye sessionId exist karta hai aur isi user ka hai
        ChatSession session = sessionRepository.findBySessionIdAndUser(targetSessionId, user.userId());
        if (session == null) {
            throw new WebApplicationException(
                    "Session not found for this user: " + targetSessionId,
                    Response.Status.NOT_FOUND
            );
        }

        String cleanQuestion = req.question().trim();
        String cleanAssumed = req.assumedAnswer().trim();

        // 2. targetSessionId pass karo as @MemoryId -> ChatMemoryConfig DB se last 6 Q&A utha lega
        LOG.infof("Resuming sessionId=%s for userId=%d", targetSessionId, user.userId());
        String rawResponse = assistant.evaluate(
                targetSessionId,
                cleanQuestion,
                cleanAssumed
        );

        String cleanedJson = rawResponse != null
                ? rawResponse
                    .replace("```json", "")
                    .replace("```", "")
                    .replace("\r", " ")
                    .replace("\n", " ")
                    .trim()
                : "";

        AssistantService.EvaluationResult eval;
        try {
            eval = objectMapper.readValue(cleanedJson, AssistantService.EvaluationResult.class);
        } catch (Exception e) {
            LOG.errorf("Failed to parse AI JSON response: %s", rawResponse);
            throw new WebApplicationException(
                    "Invalid JSON returned by AI model",
                    Response.Status.INTERNAL_SERVER_ERROR
            );
        }

        // 3. Usi purane session me naya question save karo
        ChatMessage message = new ChatMessage();
        message.session = session;
        message.questionNumber = session.messages.size() + 1;
        message.question = cleanQuestion;
        message.assumedAnswer = cleanAssumed;
        message.scoreOutOf10 = eval.scoreOutOf10() != null ? eval.scoreOutOf10() : 0;
        message.feedback = eval.feedback() != null
                ? cleanText(eval.feedback())
                : "Evaluation feedback unavailable.";
        message.expectedResult = eval.expectedResult() != null
                ? cleanText(eval.expectedResult())
                : "";
        session.messages.add(message);

        sessionRepository.flush();

        return Response.status(Response.Status.CREATED)
                .entity(new AskResponse(
                        message.scoreOutOf10,
                        message.feedback,
                        message.expectedResult
                ))
                .build();
    }
}