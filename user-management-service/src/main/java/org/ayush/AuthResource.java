package org.ayush;

import io.quarkus.elytron.security.common.BcryptUtil;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.enums.SecuritySchemeType;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.security.SecurityScheme;
import org.jboss.logging.Logger;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@SecurityScheme(
    securitySchemeName = "BearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "UUID"
)
@Path("/api/auth")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    private static final Logger LOG = Logger.getLogger(AuthResource.class);

    @Inject
    UserRepository userRepository;

    public record RegisterRequest(
            @NotBlank(message = "Username is required")
            @Pattern(
                    regexp = "^[a-zA-Z]+[1-9]{4}$",
                    message = "Username must contain letters followed by 4 digits (1-9, no 0 or spaces)"
            )
            String username,

            @NotBlank(message = "Password is required")
            @Size(min = 8, message = "Password must be at least 8 characters long")
            @Pattern(
                    regexp = ".*[^a-zA-Z0-9\\s].*",
                    message = "Password must contain at least one special character"
            )
            String password
    ) {}

    public record AuthRequest(
            @NotBlank(message = "Username is required")
            String username,

            @NotBlank(message = "Password is required")
            String password
    ) {}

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
    public Response register(@Valid RegisterRequest req) {
        String cleanUsername = req.username().trim();
        String normalizedUsername = cleanUsername.replaceAll("\\s+", "").toLowerCase();

        LOG.infof("Registration attempt for username='%s'", cleanUsername);

        User existing = userRepository.find("LOWER(REPLACE(username, ' ', '')) = ?1", normalizedUsername)
                .firstResult();
        if (existing != null) {
            LOG.warnf("Registration conflict: Username '%s' already exists", cleanUsername);
            throw new WebApplicationException("Username already exists (case ignored)", Response.Status.CONFLICT);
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
    public Response login(@Valid AuthRequest req) {
        String cleanUsername = req.username().trim();
        LOG.infof("Login attempt for username='%s'", cleanUsername);

        User user = userRepository.find("LOWER(username) = ?1", cleanUsername.toLowerCase()).firstResult();
        if (user == null || !BcryptUtil.matches(req.password(), user.password)) {
            LOG.warnf("Login unauthorized: Invalid credentials for username='%s'", cleanUsername);
            throw new WebApplicationException("Invalid username or password", Response.Status.UNAUTHORIZED);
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
    @SecurityRequirement(name = "BearerAuth")
    public Response validateToken(@HeaderParam("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            LOG.warn("Token validation failed: Missing or malformed Bearer header");
            throw new WebApplicationException("Missing Bearer token", Response.Status.UNAUTHORIZED);
        }

        String token = authHeader.substring(7).trim();
        User user = userRepository.findByAuthToken(token);

        if (user == null || user.tokenExpiry == null || user.tokenExpiry.isBefore(LocalDateTime.now())) {
            LOG.warn("Token validation failed: Token is invalid or expired");
            throw new WebApplicationException("Token is invalid or expired", Response.Status.UNAUTHORIZED);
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
    @SecurityRequirement(name = "BearerAuth")
    public Response logout(@HeaderParam("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new WebApplicationException("Missing Bearer token", Response.Status.UNAUTHORIZED);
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