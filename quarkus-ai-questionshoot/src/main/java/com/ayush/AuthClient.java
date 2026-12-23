package com.ayush;

import java.time.LocalDateTime;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@RegisterRestClient(configKey = "auth-service")
@Path("/api/auth")
public interface AuthClient {

    record ValidationResponse(
            Long userId,
            String username,
            String sessionId,
            LocalDateTime sessionStartedAt
    ) {}

    @GET
    @Path("/validate")
    @Produces(MediaType.APPLICATION_JSON)
    ValidationResponse validate(@HeaderParam("Authorization") String authHeader);
}