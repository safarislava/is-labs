package ru.ifmo.se.presentation.rest.advice;

import jakarta.persistence.PersistenceException;
import jakarta.transaction.TransactionalException;
import org.eclipse.persistence.exceptions.DatabaseException;
import ru.ifmo.se.application.exception.StorageException;

import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import javax.transaction.xa.XAException;

final class ThrowableChain {

    private final List<Throwable> throwables;

    private ThrowableChain(List<Throwable> throwables) {
        this.throwables = throwables;
    }

    static ThrowableChain from(Throwable root) {
        return new ThrowableChain(collect(root));
    }

    <T extends Throwable> T findCause(Class<T> targetClass) {
        for (Throwable current : throwables) {
            if (targetClass.isInstance(current)) {
                return targetClass.cast(current);
            }
        }
        return null;
    }

    String findSqlState() {
        for (Throwable current : throwables) {
            if (current instanceof SQLException sqlEx) {
                String sqlState = sqlEx.getSQLState();
                if (sqlState != null && !sqlState.isBlank()) {
                    return sqlState;
                }
            }
        }
        return "";
    }

    boolean hasDatabaseOrStorageCause() {
        for (Throwable current : throwables) {
            if (current instanceof StorageException
                    || current instanceof DatabaseException
                    || current instanceof PersistenceException
                    || current instanceof TransactionalException
                    || current instanceof SQLException
                    || current instanceof XAException) {
                return true;
            }
        }
        return false;
    }

    boolean hasDatabaseUnavailableCause(boolean allowXaRmFail) {
        for (Throwable current : throwables) {
            if (isConnectionFailure(current)) {
                return true;
            }
            if (allowXaRmFail
                    && current instanceof XAException xaEx
                    && xaEx.errorCode == XAException.XAER_RMFAIL) {
                return true;
            }
        }
        return false;
    }

    private static boolean isConnectionFailure(Throwable throwable) {
        return throwable instanceof SQLTransientConnectionException
                || throwable instanceof SQLNonTransientConnectionException
                || throwable instanceof SQLTimeoutException
                || throwable instanceof SQLRecoverableException
                || throwable instanceof IOException
                || throwable instanceof DatabaseException dbEx && dbEx.isCommunicationFailure();
    }

    private static List<Throwable> collect(Throwable root) {
        List<Throwable> result = new ArrayList<>();
        if (root == null) {
            return result;
        }
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Throwable> deque = new ArrayDeque<>();
        visited.add(root);
        deque.addFirst(root);
        while (!deque.isEmpty()) {
            Throwable current = deque.removeFirst();
            result.add(current);
            if (current instanceof SQLException sqlEx) {
                pushFrontIfUnvisited(sqlEx.getNextException(), visited, deque);
            }
            if (current instanceof DatabaseException dbEx) {
                pushFrontIfUnvisited(dbEx.getInternalException(), visited, deque);
            }
            pushFrontIfUnvisited(current.getCause(), visited, deque);
            for (Throwable suppressed : current.getSuppressed()) {
                if (suppressed != null && visited.add(suppressed)) {
                    deque.addLast(suppressed);
                }
            }
        }
        return result;
    }

    private static void pushFrontIfUnvisited(Throwable candidate, Set<Throwable> visited, Deque<Throwable> deque) {
        if (candidate != null && visited.add(candidate)) {
            deque.addFirst(candidate);
        }
    }
}
