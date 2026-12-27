package dev.lifesteal.persistence;

/** 데이터베이스를 열거나 사용할 수 없을 때 발생한다. */
public final class DatabaseException extends RuntimeException {

    public DatabaseException(String message) {
        super(message);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}
