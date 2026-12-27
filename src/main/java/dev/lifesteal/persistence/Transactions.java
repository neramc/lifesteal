package dev.lifesteal.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** 명시적인 {@code BEGIN IMMEDIATE} 트랜잭션 경계. */
final class Transactions {

    private Transactions() {}

    interface Body<T> {
        T run() throws SQLException;
    }

    /** 본문이 예외 없이 끝나면 커밋하고, 그렇지 않으면 롤백한 뒤 원래 예외를 다시 던진다. */
    static <T> T run(Connection connection, Body<T> body) throws SQLException {
        execute(connection, "BEGIN IMMEDIATE");
        try {
            T value = body.run();
            execute(connection, "COMMIT");
            return value;
        } catch (Throwable failure) {
            try {
                execute(connection, "ROLLBACK");
            } catch (SQLException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
                throw new RollbackFailedException(failure);
            }
            throw failure;
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    /** 연결 상태를 알 수 없으므로 이 연결은 더 이상 사용하면 안 된다. */
    static final class RollbackFailedException extends SQLException {
        RollbackFailedException(Throwable cause) {
            super("트랜잭션을 롤백하지 못했습니다.", cause);
        }
    }
}
