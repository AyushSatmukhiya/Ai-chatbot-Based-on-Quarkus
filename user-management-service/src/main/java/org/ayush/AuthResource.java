package org.ayush;

import io.quarkus.elytron.security.common.BcryptUtil;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Path("/api/auth")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    private static final Logger LOG = Logger.getLogger(AuthResource.class);

    @Inject
    UserRepository userRepository;

    public record AuthRequest(String username, String password) {}

    // 1. REGISTER NEW USER
    @POST
    @Path("/register")
    @Transactional
    public Response register(AuthRequest req) {
        if (req == null || req.username() == null || req.username().isBlank()
                || req.password() == null || req.password().isBlank()) {
            LOG.warn("Registration failed: Missing username or password");
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(Map.of("error", "Username and password are required"))
                    .build();
        }

        String cleanUsername = req.username().trim();
        LOG.infof("Registration attempt for username='%s'", cleanUsername);

        if (userRepository.findByUsername(cleanUsername) != null) {
            LOG.warnf("Registration conflict: Username '%s' already exists", cleanUsername);
            return Response.status(Response.Status.CONFLICT)
                    .entity(Map.of("error", "Username already exists"))
                    .build();
        }

        User user = new User();
        user.username = cleanUsername;
        user.password = BcryptUtil.bcryptHash(req.password());
        userRepository.persist(user);

        LOG.infof("User registered successfully: userId=%d, username='%s'", user.id, user.username);

        return Response.status(Response.Status.CREATED)
                .entity(Map.of(
                        "message", "User registered successfully",
                        "userId", user.id,
                        "username", user.username
                ))
                .build();
    }

    // 2. LOGIN & GENERATE UUID TOKEN WITH EXPIRATION
    @POST
    @Path("/login")
    @Transactional
    public Response login(AuthRequest req) {
        if (req == null || req.username() == null || req.password() == null) {
            LOG.warn("Login failed: Missing username or password in request");
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(Map.of("error", "Username and password are required"))
                    .build();
        }

        String cleanUsername = req.username().trim();
        LOG.infof("Login attempt for username='%s'", cleanUsername);

        User user = userRepository.findByUsername(cleanUsername);
        if (user == null || !BcryptUtil.matches(req.password(), user.password)) {
            LOG.warnf("Login unauthorized: Invalid credentials for username='%s'", cleanUsername);
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(Map.of("error", "Invalid username or password"))
                    .build();
        }

        // Generate fresh UUID token with 15-minute expiry
        user.authToken = UUID.randomUUID().toString();
        user.tokenExpiry = LocalDateTime.now().plusMinutes(15);

        LOG.infof("Login successful for userId=%d, username='%s' | Token expiresAt=%s",
                user.id, user.username, user.tokenExpiry);

        return Response.ok(Map.of(
                "message", "Login successful",
                "userId", user.id,
                "username", user.username,
                "token", user.authToken,
                "expiresAt", user.tokenExpiry.toString()
        )).build();
    }

    // 3. VALIDATE TOKEN (Called internally by ai-questionshoot AuthClient)
    @GET
    @Path("/validate")
    public Response validateToken(@HeaderParam("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            LOG.warn("Token validation failed: Missing or malformed Bearer header");
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(Map.of("error", "Missing Bearer token"))
                    .build();
        }

        String token = authHeader.substring(7).trim();
        User user = userRepository.findByAuthToken(token);

        if (user == null || user.tokenExpiry == null || user.tokenExpiry.isBefore(LocalDateTime.now())) {
            LOG.warn("Token validation failed: Token is invalid or expired");
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(Map.of("error", "Token is invalid or expired"))
                    .build();
        }

        LOG.debugf("Token validated for userId=%d, username='%s'", user.id, user.username);

        // Exact fields matching AuthClient.UserValidationResponse(Long userId, String username)
        return Response.ok(Map.of(
                "userId", user.id,
                "username", user.username
        )).build();
    }

    // 4. LOGOUT (Invalidates token immediately)
    @POST
    @Path("/logout")
    @Transactional
    public Response logout(@HeaderParam("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            LOG.warn("Logout failed: Missing Bearer token");
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(Map.of("error", "Missing Bearer token"))
                    .build();
        }

        String token = authHeader.substring(7).trim();
        User user = userRepository.findByAuthToken(token);

        if (user != null) {
            user.authToken = null;
            user.tokenExpiry = null;
            LOG.infof("User logged out successfully: userId=%d, username='%s'", user.id, user.username);
        } else {
            LOG.warn("Logout called with an already invalid or non-existent token");
        }

        return Response.ok(Map.of("message", "Logged out successfully")).build();
    }
}