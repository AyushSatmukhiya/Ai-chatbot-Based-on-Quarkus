package com.ayush;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

@RegisterRestClient(configKey = "auth-service")
@Path("/api/auth")
public interface AuthClient {

    @GET
    @Path("/validate")
    @Produces(MediaType.APPLICATION_JSON)
    UserValidationResponse validate(@HeaderParam("Authorization") String authHeader);

    record UserValidationResponse(Long userId, String username) {}
}