package org.ayush;

import io.quarkus.elytron.security.common.BcryptUtil;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import java.util.concurrent.ThreadLocalRandom;
import java.time.LocalDateTime;
import java.util.UUID;

@Path("/api/auth")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    private static final Logger LOG = Logger.getLogger(AuthResource.class);

    @Inject
    UserRepository userRepository;

    public record AuthRequest(String username, String password) {}
    public record MessageResponse(String message) {}
    public record RegisterResponse(String message, Long userId, String username) {}
    public record LoginResponse(
            String message,
            Long userId,
            String username,
            String token,
            String sessionId,
            LocalDateTime sessionStartedAt,
            LocalDateTime expiresAt
    ) {}
    public record ValidationResponse(
            Long userId,
            String username,
            String sessionId,
            LocalDateTime sessionStartedAt
    ) {}

    @POST
    @Path("/register")
    @Transactional
    public Response register(AuthRequest req) {
        if (req == null || req.username() == null || req.username().isBlank()
                || req.password() == null || req.password().isBlank()) {
            LOG.warn("Registration failed: Missing username or password");
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(new MessageResponse("Username and password are required"))
                    .build();
        }

        String cleanUsername = req.username().trim();
        LOG.infof("Registration attempt for username='%s'", cleanUsername);

        if (userRepository.findByUsername(cleanUsername) != null) {
            LOG.warnf("Registration conflict: Username '%s' already exists", cleanUsername);
            return Response.status(Response.Status.CONFLICT)
                    .entity(new MessageResponse("Username already exists"))
                    .build();
        }

        User user = new User();
        user.username = cleanUsername;
        user.password = BcryptUtil.bcryptHash(req.password());
        userRepository.persist(user);

        LOG.infof("User registered successfully: userId=%d, username='%s'", user.id, user.username);

        return Response.status(Response.Status.CREATED)
                .entity(new RegisterResponse("User registered successfully", user.id, user.username))
                .build();
    }

    @POST
    @Path("/login")
    @Transactional
    public Response login(AuthRequest req) {
        if (req == null || req.username() == null || req.password() == null) {
            LOG.warn("Login failed: Missing username or password in request");
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(new MessageResponse("Username and password are required"))
                    .build();
        }

        String cleanUsername = req.username().trim();
        LOG.infof("Login attempt for username='%s'", cleanUsername);

        User user = userRepository.findByUsername(cleanUsername);
        if (user == null || !BcryptUtil.matches(req.password(), user.password)) {
            LOG.warnf("Login unauthorized: Invalid credentials for username='%s'", cleanUsername);
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(new MessageResponse("Invalid username or password"))
                    .build();
        }

        user.authToken = UUID.randomUUID().toString();
        user.tokenExpiry = LocalDateTime.now().plusMinutes(15);
        int random4Digit = ThreadLocalRandom.current().nextInt(1000, 10000);
        user.sessionId = "100" + random4Digit;
        user.sessionStartedAt = LocalDateTime.now();

        LOG.infof("Login successful for userId=%d, username='%s', sessionId=%s",
                user.id, user.username, user.sessionId);

        return Response.ok(new LoginResponse(
                "Login successful",
                user.id,
                user.username,
                user.authToken,
                user.sessionId,
                user.sessionStartedAt,
                user.tokenExpiry
        )).build();
    }

    @GET
    @Path("/validate")
    public Response validateToken(@HeaderParam("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            LOG.warn("Token validation failed: Missing or malformed Bearer header");
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(new MessageResponse("Missing Bearer token"))
                    .build();
        }

        String token = authHeader.substring(7).trim();
        User user = userRepository.findByAuthToken(token);

        if (user == null || user.tokenExpiry == null || user.tokenExpiry.isBefore(LocalDateTime.now())) {
            LOG.warn("Token validation failed: Token is invalid or expired");
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(new MessageResponse("Token is invalid or expired"))
                    .build();
        }

        return Response.ok(new ValidationResponse(
                user.id,
                user.username,
                user.sessionId,
                user.sessionStartedAt
        )).build();
    }

    @POST
    @Path("/logout")
    @Transactional
    public Response logout(@HeaderParam("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(new MessageResponse("Missing Bearer token"))
                    .build();
        }

        String token = authHeader.substring(7).trim();
        User user = userRepository.findByAuthToken(token);

        if (user != null) {
            user.authToken = null;
            user.tokenExpiry = null;
            user.sessionId = null;
            user.sessionStartedAt = null;
        }

        return Response.ok(new MessageResponse("Logged out successfully")).build();
    }
}