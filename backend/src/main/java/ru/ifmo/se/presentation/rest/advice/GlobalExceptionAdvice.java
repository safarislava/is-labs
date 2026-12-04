package ru.ifmo.se.presentation.rest.advice;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import ru.ifmo.se.presentation.dto.response.ErrorResponse;

import java.time.ZonedDateTime;
import java.util.List;

@Provider
public class GlobalExceptionAdvice implements ExceptionMapper<Throwable> {

    @Override
    public Response toResponse(Throwable exception) {
        Response resolved = DatabaseExceptionResolver.tryResolve(exception);
        if (resolved != null) {
            return resolved;
        }
        ErrorResponse errorResponse = new ErrorResponse(
                "Внутренняя ошибка сервера",
                Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(),
                ZonedDateTime.now(),
                List.of()
        );
        return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                .entity(errorResponse)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
