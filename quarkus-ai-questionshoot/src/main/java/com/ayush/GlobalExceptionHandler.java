package com.ayush;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tools.jackson.core.JacksonException;

public class GlobalExceptionHandler {

    private static final Logger LOG = Logger.getLogger(GlobalExceptionHandler.class);

    public record ErrorResponse(
            int status,
            String error,
            String message,
            Map<String, String> details,
            LocalDateTime timestamp
    ) {}

    private Response build(Response.Status status, String error, String message, Map<String, String> details) {
        return Response.status(status)
                .type(MediaType.APPLICATION_JSON)
                .entity(new ErrorResponse(
                        status.getStatusCode(),
                        error,
                        message,
                        details == null || details.isEmpty() ? null : details,
                        LocalDateTime.now()
                ))
                .build();
    }

    @ServerExceptionMapper
    public Response handleValidation(ConstraintViolationException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            String path = violation.getPropertyPath().toString();
            String field = path.contains(".") ? path.substring(path.lastIndexOf('.') + 1) : path;
            fieldErrors.put(field, violation.getMessage());
        }
        LOG.warnf("Validation failed: %s", fieldErrors);
        return build(Response.Status.BAD_REQUEST, "Validation Failed", "Invalid request data", fieldErrors);
    }

    @ServerExceptionMapper
    public Response handleJsonError(JacksonException ex) {
        LOG.warnf("Malformed JSON request: %s", ex.getOriginalMessage());
        return build(Response.Status.BAD_REQUEST, "Bad Request", "Malformed JSON request body", null);
    }

    @ServerExceptionMapper
    public Response handleDownstreamUnavailable(ProcessingException ex) {
        LOG.errorf("Downstream service unreachable: %s", ex.getMessage());
        return build(
                Response.Status.SERVICE_UNAVAILABLE,
                "Service Unavailable",
                "Auth service or AI model is currently unreachable. Please try again.",
                null
        );
    }

    @ServerExceptionMapper
    public Response handleWebAppException(WebApplicationException ex) {
        Response original = ex.getResponse();
        int code = original != null ? original.getStatus() : 500;
        Response.Status status = Response.Status.fromStatusCode(code);
        if (status == null) {
            status = Response.Status.INTERNAL_SERVER_ERROR;
        }
        String message = ex.getMessage() != null ? ex.getMessage() : status.getReasonPhrase();
        return build(status, status.getReasonPhrase(), message, null);
    }

    @ServerExceptionMapper
    public Response handleUnexpected(Exception ex) {
        LOG.error("Unhandled exception in quarkus-ai-questionshoot", ex);
        return build(
                Response.Status.INTERNAL_SERVER_ERROR,
                "Internal Server Error",
                "Something went wrong. Please try again later.",
                null
        );
    }
}