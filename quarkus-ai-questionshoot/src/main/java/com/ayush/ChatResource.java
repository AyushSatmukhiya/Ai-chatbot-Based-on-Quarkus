package com.ayush;

import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Map;

@Path("/api/chat")
@Produces(MediaType.APPLICATION_JSON)
public class ChatResource {

    private static final Logger LOG = Logger.getLogger(ChatResource.class);

    @Inject
    AssistantService assistant;

    @Inject
    ChatHistoryRepository historyRepository;

    @Inject
    @RestClient
    AuthClient authClient;

    // Helper method: Bearer token ko Auth Service se validate karke userId nikalega
    private Long validateAndGetUserId(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            LOG.warn("Unauthorized request: Missing or invalid Authorization Bearer header");
            throw new WebApplicationException(
                    Response.status(Response.Status.UNAUTHORIZED)
                            .entity(Map.of("error", "Authorization Bearer token is missing"))
                            .build()
            );
        }
        try {
            AuthClient.UserValidationResponse user = authClient.validate(authHeader);
            if (user == null || user.userId() == null) {
                LOG.warn("Token validation returned null user or userId");
                throw new WebApplicationException(Response.Status.UNAUTHORIZED);
            }
            LOG.debugf("Token validated successfully for userId=%d", user.userId());
            return user.userId();
        } catch (WebApplicationException e) {
            throw e;
        } catch (Exception e) {
            LOG.errorf("Token validation failed via Auth Service: %s", e.getMessage());
            throw new WebApplicationException(
                    Response.status(Response.Status.UNAUTHORIZED)
                            .entity(Map.of("error", "Invalid or expired token"))
                            .build()
            );
        }
    }

    // 1. ASK AI & SAVE TO POSTGRESQL (User-Specific)
    @POST
    @Path("/ask")
    @Consumes(MediaType.TEXT_PLAIN)
    public Response askAndSave(
            @HeaderParam("Authorization") String authHeader,
            String prompt) {

        Long userId = validateAndGetUserId(authHeader);

        if (prompt == null || prompt.isBlank()) {
            LOG.warnf("User userId=%d sent an empty or blank prompt", userId);
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(Map.of("error", "Prompt cannot be empty"))
                    .build();
        }

        String cleanPrompt = prompt.trim();
        LOG.infof("User userId=%d asked: '%s' | Calling Ollama...", userId, cleanPrompt);

        long startTime = System.currentTimeMillis();
        String aiResponse = assistant.chat(cleanPrompt);
        long timeTaken = System.currentTimeMillis() - startTime;

        LOG.infof("Ollama generated reply for userId=%d in %d ms", userId, timeTaken);

        ChatHistory saved = historyRepository.saveChat(userId, cleanPrompt, aiResponse);
        LOG.infof("Chat saved in PostgreSQL with id=%d for userId=%d", saved.id, userId);

        return Response.status(Response.Status.CREATED)
                .entity(Map.of(
                        "id", saved.id,
                        "userId", saved.userId,
                        "question", saved.question,
                        "answer", saved.answer
                ))
                .build();
    }

    // 2. GET ALL HISTORY OF LOGGED-IN USER (Newest First)
    @GET
    @Path("/history")
    public List<ChatHistory> getAll(@HeaderParam("Authorization") String authHeader) {
        Long userId = validateAndGetUserId(authHeader);
        LOG.infof("Fetching all chat history for userId=%d", userId);
        return historyRepository.findAllByUserNewestFirst(userId);
    }

    // 3. GET SINGLE CHAT BY ID (Only if it belongs to logged-in user)
    @GET
    @Path("/history/{id}")
    public Response getById(
            @HeaderParam("Authorization") String authHeader,
            @PathParam("id") Long id) {

        Long userId = validateAndGetUserId(authHeader);
        LOG.infof("User userId=%d requested chat history id=%d", userId, id);
        ChatHistory record = historyRepository.findByIdAndUser(id, userId);

        if (record == null) {
            LOG.warnf("Chat history id=%d not found or does not belong to userId=%d", id, userId);
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(Map.of("error", "Chat history not found with id: " + id))
                    .build();
        }
        return Response.ok(record).build();
    }

    // 4. DELETE SINGLE CHAT BY ID (Only if it belongs to logged-in user)
    @DELETE
    @Path("/history/{id}")
    @Transactional
    public Response deleteById(
            @HeaderParam("Authorization") String authHeader,
            @PathParam("id") Long id) {

        Long userId = validateAndGetUserId(authHeader);
        boolean deleted = historyRepository.deleteByIdAndUser(id, userId);

        if (!deleted) {
            LOG.warnf("Delete failed: Chat history id=%d not found for userId=%d", id, userId);
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(Map.of("error", "Chat history not found with id: " + id))
                    .build();
        }
        LOG.infof("User userId=%d deleted chat history id=%d", userId, id);
        return Response.ok(Map.of("message", "Chat history deleted successfully", "id", id)).build();
    }

    // 5. DELETE ALL HISTORY OF LOGGED-IN USER
    @DELETE
    @Path("/history")
    @Transactional
    public Response deleteAll(@HeaderParam("Authorization") String authHeader) {
        Long userId = validateAndGetUserId(authHeader);
        long deletedCount = historyRepository.deleteAllByUser(userId);
        LOG.infof("User userId=%d cleared all chat history (deletedCount=%d)", userId, deletedCount);

        return Response.ok(Map.of(
                "message", "All your chat history deleted",
                "deletedCount", deletedCount
        )).build();
    }
}