package dev.lifesteal.persistence;

import java.time.Duration;
import org.sqlite.SQLiteConfig.JournalMode;
import org.sqlite.SQLiteConfig.SynchronousMode;

/**
 * SQLite 연결 설정.
 *
 * @param queueCapacity 대기할 수 있는 작업 수. 가득 차면 새 작업은 즉시 실패한다.
 */
public record DatabaseOptions(
        JournalMode journalMode, SynchronousMode synchronous, Duration busyTimeout, int queueCapacity) {

    public static final DatabaseOptions DEFAULT =
            new DatabaseOptions(JournalMode.WAL, SynchronousMode.FULL, Duration.ofSeconds(5), 1024);

    public DatabaseOptions {
        if (busyTimeout.isNegative() || queueCapacity < 1) {
            throw new IllegalArgumentException("busyTimeout은 0 이상, queueCapacity는 1 이상이어야 합니다.");
        }
    }
}
