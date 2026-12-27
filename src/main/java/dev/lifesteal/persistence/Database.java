package dev.lifesteal.persistence;

import dev.lifesteal.domain.PlayerState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.sqlite.SQLiteConfig;

/**
 * SQLite를 단일 스레드에서 순서대로 사용하는 유일한 진입점.
 *
 * <p>연결은 전용 스레드에서만 만들고 사용한다. 제출한 순서가 곧 커밋 순서다. 반환된 {@link CompletableFuture}는 전용 스레드에서
 * 완료되므로, 이어지는 콜백은 오래 걸리는 일을 하면 안 된다.
 */
public final class Database {

    private static final String THREAD_NAME = "lifesteal-database";

    private final Path file;
    private final DatabaseOptions options;
    private final Clock clock;
    private final List<Consumer<Collection<PlayerState>>> commitListeners = new CopyOnWriteArrayList<>();
    private final Logger logger;
    private final ThreadPoolExecutor executor;

    /** 전용 스레드에서만 접근한다. */
    private Connection connection;

    private Database(Path file, DatabaseOptions options, Clock clock, Logger logger) {
        this.file = file;
        this.options = options;
        this.clock = clock;
        this.logger = logger;
        this.executor = new ThreadPoolExecutor(
                1,
                1,
                0,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(options.queueCapacity()),
                Thread.ofPlatform().name(THREAD_NAME).daemon().factory());
    }

    /** 트랜잭션 하나로 실행할 작업. 예외를 던지면 모든 변경이 롤백된다. */
    @FunctionalInterface
    public interface Work<T> {
        T run(UnitOfWork work) throws SQLException;
    }

    /**
     * 파일을 열고 스키마를 준비한다. 완료될 때까지 호출 스레드를 막으므로 서버 시작 단계에서만 호출한다.
     *
     * @throws DatabaseException 파일이 손상되었거나 스키마가 호환되지 않을 때. 기존 파일은 변경하지 않는다.
     */
    public static Database open(
            Path file, DatabaseOptions options, Clock clock, List<Migration> migrations, Logger logger) {
        Database database = new Database(file, options, clock, logger);
        try {
            CompletableFuture.runAsync(() -> database.initialize(migrations), database.executor)
                    .join();
            return database;
        } catch (CompletionException exception) {
            database.executor.shutdownNow();
            throw exception.getCause() instanceof DatabaseException known
                    ? known
                    : new DatabaseException("데이터베이스를 열 수 없습니다: " + file, exception.getCause());
        }
    }

    /**
     * 커밋된 플레이어 상태를 받을 대상을 등록한다. 전용 스레드에서 커밋 순서대로, 해당 작업의 future가 완료되기 전에 호출된다.
     */
    public void onCommit(Consumer<Collection<PlayerState>> listener) {
        commitListeners.add(listener);
    }

    /** 작업을 대기열에 넣는다. 대기열이 가득 찼거나 종료 중이면 실패한 future를 반환한다. */
    public <T> CompletableFuture<T> submit(Work<T> work) {
        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            executor.execute(() -> execute(work, result));
        } catch (RejectedExecutionException exception) {
            result.completeExceptionally(new DatabaseException("데이터베이스가 새 요청을 받을 수 없습니다.", exception));
        }
        return result;
    }

    /**
     * 새 요청을 막고, 이미 제출된 작업을 모두 처리한 뒤 연결을 닫는다.
     *
     * @return 제한 시간 안에 모든 작업이 끝났는지 여부
     */
    public boolean close(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        executor.shutdown();
        try {
            if (executor.awaitTermination(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
                // 전용 스레드가 끝난 뒤이므로 이 스레드가 연결을 이어받아도 동시 접근이 없다.
                closeConnection();
                return true;
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        int abandoned = executor.shutdownNow().size();
        logger.error(
                "데이터베이스 작업이 {}ms 안에 끝나지 않았습니다. 처리하지 못한 작업: {}개",
                timeout.toMillis() - TimeUnit.NANOSECONDS.toMillis(Math.max(0, deadline - System.nanoTime())),
                abandoned);
        return false;
    }

    private <T> void execute(Work<T> work, CompletableFuture<T> result) {
        T value;
        Collection<PlayerState> changed;
        try {
            Connection current = openConnection();
            UnitOfWork unit = new UnitOfWork(current, clock.millis());
            value = Transactions.run(current, () -> work.run(unit));
            changed = unit.changedPlayers();
        } catch (Throwable failure) {
            if (failure instanceof Transactions.RollbackFailedException) {
                logger.error("롤백에 실패해 데이터베이스 연결을 다시 엽니다.", failure);
                closeConnection();
            }
            result.completeExceptionally(failure);
            return;
        }
        if (!changed.isEmpty()) {
            notifyCommitted(changed);
        }
        result.complete(value);
    }

    private void notifyCommitted(Collection<PlayerState> changed) {
        for (Consumer<Collection<PlayerState>> listener : commitListeners) {
            try {
                listener.accept(changed);
            } catch (RuntimeException exception) {
                logger.error("커밋된 상태를 알리는 중 오류가 발생했습니다.", exception);
            }
        }
    }

    private void initialize(List<Migration> migrations) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Connection opened = openConnection();
            checkIntegrity(opened);
            new SchemaMigrator(file, migrations, logger).migrate(opened, clock.millis());
        } catch (DatabaseException exception) {
            closeConnection();
            throw exception;
        } catch (Exception exception) {
            closeConnection();
            throw new DatabaseException("데이터베이스를 열 수 없습니다: " + file, exception);
        }
    }

    private Connection openConnection() throws SQLException {
        if (connection == null) {
            SQLiteConfig config = new SQLiteConfig();
            config.enforceForeignKeys(true);
            config.setJournalMode(options.journalMode());
            config.setSynchronous(options.synchronous());
            config.setBusyTimeout(Math.toIntExact(options.busyTimeout().toMillis()));
            connection = config.createConnection("jdbc:sqlite:" + file.toAbsolutePath());
        }
        return connection;
    }

    private static void checkIntegrity(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("PRAGMA quick_check(1)")) {
            String message = result.next() ? result.getString(1) : "결과 없음";
            if (!"ok".equalsIgnoreCase(message)) {
                throw new DatabaseException("데이터베이스 파일이 손상되었습니다: " + message);
            }
        }
    }

    private void closeConnection() {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException exception) {
            logger.warn("데이터베이스 연결을 닫는 중 오류가 발생했습니다.", exception);
        } finally {
            connection = null;
        }
    }
}
