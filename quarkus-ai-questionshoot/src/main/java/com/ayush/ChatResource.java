package com.ayush;

import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import java.time.LocalDateTime;
import java.util.List;

@Path("/api/chat")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ChatResource {

    private static final Logger LOG = Logger.getLogger(ChatResource.class);

    @Inject
    AssistantService assistant;

    @Inject
    ChatSessionRepository sessionRepository;

    @Inject
    @RestClient
    AuthClient authClient;

    public record AskRequest(String question, String assumedAnswer) {}
    public record MessageResponse(String message) {}
    public record ChatEntryResponse(
            Long messageId,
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

    private AuthClient.ValidationResponse validateUser(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new WebApplicationException(
                    Response.status(Response.Status.UNAUTHORIZED)
                            .entity(new MessageResponse("Authorization Bearer token is missing"))
                            .build()
            );
        }
        try {
            AuthClient.ValidationResponse user = authClient.validate(authHeader);
            if (user == null || user.userId() == null || user.sessionId() == null) {
                throw new WebApplicationException(
                        Response.status(Response.Status.UNAUTHORIZED)
                                .entity(new MessageResponse("Invalid session or token"))
                                .build()
                );
            }
            return user;
        } catch (WebApplicationException e) {
            throw e;
        } catch (Exception e) {
            LOG.errorf("Token validation failed: %s", e.getMessage());
            throw new WebApplicationException(
                    Response.status(Response.Status.UNAUTHORIZED)
                            .entity(new MessageResponse("Invalid or expired token"))
                            .build()
            );
        }
    }

    private ChatEntryResponse toEntryResponse(ChatMessage msg) {
        return new ChatEntryResponse(
                msg.id,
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
            AskRequest req) {

        AuthClient.ValidationResponse user = validateUser(authHeader);

        if (req == null || req.question() == null || req.question().isBlank()
                || req.assumedAnswer() == null || req.assumedAnswer().isBlank()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(new MessageResponse("Both question and assumedAnswer are required"))
                    .build();
        }

        String cleanQuestion = req.question().trim();
        String cleanAssumed = req.assumedAnswer().trim();

        LOG.infof("Evaluating for userId=%d, sessionId=%s", user.userId(), user.sessionId());
        AssistantService.EvaluationResult eval = assistant.evaluate(cleanQuestion, cleanAssumed);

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

        ChatMessage message = new ChatMessage();
        message.session = session;
        message.question = cleanQuestion;
        message.assumedAnswer = cleanAssumed;
        message.scoreOutOf10 = eval.scoreOutOf10() != null ? eval.scoreOutOf10() : 0;
message.feedback = eval.feedback() != null ? eval.feedback() : "Evaluation feedback unavailable.";
message.expectedResult = eval.expectedResult() != null ? eval.expectedResult() : "";
        session.messages.add(message);

        sessionRepository.flush();

        return Response.status(Response.Status.CREATED)
                .entity(toEntryResponse(message))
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
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(new MessageResponse("No questions asked in current session yet"))
                    .build();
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
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(new MessageResponse("Session not found: " + sessionId))
                    .build();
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
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(new MessageResponse("Session not found: " + sessionId))
                    .build();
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
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(new MessageResponse("No sessions found to delete"))
                    .build();
        }
        sessions.forEach(sessionRepository::delete);
        return Response.ok(new MessageResponse("All chat history deleted successfully")).build();
    }


}