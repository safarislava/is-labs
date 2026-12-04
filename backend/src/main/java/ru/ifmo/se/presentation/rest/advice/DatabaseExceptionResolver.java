package ru.ifmo.se.presentation.rest.advice;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import ru.ifmo.se.application.exception.StorageException;
import ru.ifmo.se.presentation.dto.response.ErrorResponse;

import javax.transaction.xa.XAException;

public final class DatabaseExceptionResolver {

    private static final String SERIALIZATION_FAILURE = "40001";
    private static final String DEADLOCK_DETECTED = "40P01";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String NOT_NULL_VIOLATION = "23502";
    private static final String CHECK_VIOLATION = "23514";

    private static final String DB_UNAVAILABLE_MESSAGE = "База данных недоступна. Повторите попытку позже";

    private DatabaseExceptionResolver() {
    }

    public static Response tryResolve(Throwable exception) {
        ThrowableChain chain = ThrowableChain.from(exception);
        if (!chain.hasDatabaseOrStorageCause()) {
            return null;
        }
        return resolveChain(chain);
    }

    public static Response resolve(Throwable exception) {
        return resolveChain(ThrowableChain.from(exception));
    }

    private static Response resolveChain(ThrowableChain chain) {

        StorageException storageException = chain.findCause(StorageException.class);
        if (storageException != null) {
            return response(
                    Response.Status.SERVICE_UNAVAILABLE,
                    storageException.getLocalizedMessage()
            );
        }

        String state = chain.findSqlState();
        Response sqlStateResponse = resolveSqlState(state);
        if (sqlStateResponse != null) {
            return sqlStateResponse;
        }

        if (chain.hasDatabaseUnavailableCause(state.isEmpty())) {
            return response(
                    Response.Status.SERVICE_UNAVAILABLE,
                    DB_UNAVAILABLE_MESSAGE
            );
        }

        if (chain.findCause(XAException.class) != null) {
            return response(
                    Response.Status.INTERNAL_SERVER_ERROR,
                    "Ошибка распределенной транзакции (2PC): изменения отменены"
            );
        }

        return response(
                Response.Status.INTERNAL_SERVER_ERROR,
                "Ошибка при обращении к базе данных"
        );
    }

    private static Response resolveSqlState(String state) {
        if (state.isEmpty()) {
            return null;
        }
        if (SERIALIZATION_FAILURE.equals(state) || DEADLOCK_DETECTED.equals(state)) {
            return response(
                    Response.Status.CONFLICT,
                    "Конфликт параллельного изменения данных: объект был изменен другим пользователем"
            );
        }
        if (isUnavailableSqlState(state)) {
            return response(Response.Status.SERVICE_UNAVAILABLE, DB_UNAVAILABLE_MESSAGE);
        }
        if (state.startsWith("23")) {
            return resolveIntegrityViolation(state);
        }
        if (state.startsWith("22")) {
            return response(Response.Status.BAD_REQUEST, "Некорректный формат или значение данных");
        }
        return null;
    }

    private static Response resolveIntegrityViolation(String state) {
        String message = switch (state) {
            case UNIQUE_VIOLATION -> "Нарушение уникальности данных";
            case FOREIGN_KEY_VIOLATION -> "Нарушение целостности ссылок данных";
            case NOT_NULL_VIOLATION -> "Отсутствует обязательное поле данных";
            case CHECK_VIOLATION -> "Нарушение ограничений проверки данных";
            default -> "Нарушение ограничений целостности данных";
        };
        return response(Response.Status.BAD_REQUEST, message);
    }

    private static boolean isUnavailableSqlState(String state) {
        return state.startsWith("08")
                || state.startsWith("53")
                || state.startsWith("57")
                || state.startsWith("58");
    }

    private static Response response(Response.Status status, String message) {
        return Response.status(status)
                .entity(new ErrorResponse(message, status.getStatusCode()))
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
