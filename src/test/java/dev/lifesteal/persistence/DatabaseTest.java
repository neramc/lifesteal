package dev.lifesteal.persistence;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.TokenOrigin;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.support.MutableClock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

@Tag("sqlite")
class DatabaseTest {

    private static final UUID ALEX = new UUID(0, 1);

    @TempDir
    Path directory;

    private Path file;
    private Database database;

    @BeforeEach
    void open() {
        file = directory.resolve("lifesteal.db");
        database = open(DatabaseOptions.DEFAULT);
    }

    @AfterEach
    void close() {
        database.close(Duration.ofSeconds(10));
    }

    private Database open(DatabaseOptions options) {
        return Database.open(
                file, options, new MutableClock(), Migration.ALL, LoggerFactory.getLogger(DatabaseTest.class));
    }

    private static Throwable failureOf(CompletableFuture<?> future) {
        return assertThrows(CompletionException.class, () -> await(future)).getCause();
    }

    @Test
    void failureRollsBackEveryChangeAndNotifiesNobody() {
        List<Collection<PlayerState>> notified = new ArrayList<>();
        database.onCommit(notified::add);
        var failed = database.submit(work -> {
            PlayerState state = work.register(ALEX, "Alex", 10);
            work.save(state.withHearts(9));
            throw new IllegalStateException("중간 실패");
        });
        assertInstanceOf(IllegalStateException.class, failureOf(failed));
        assertTrue(await(database.submit(work -> work.players().find(ALEX))).isEmpty());
        assertEquals(List.of(), notified);
    }

    @Test
    void constraintViolationRollsBackAndKeepsDatabaseUsable() {
        await(database.submit(work -> work.register(ALEX, "Alex", 10)));
        var failed = database.submit(work -> {
            PlayerState state = work.players().find(ALEX).orElseThrow();
            work.save(state.withHearts(3));
            work.tokens().addDelivery(ItemToken.create(TokenType.HEART), ALEX);
            return null;
        });
        assertInstanceOf(SQLException.class, failureOf(failed));
        assertEquals(
                10,
                await(database.submit(work -> work.players().find(ALEX)))
                        .orElseThrow()
                        .hearts());
    }

    @Test
    void staleStateCannotOverwriteNewerState() {
        PlayerState original = await(database.submit(work -> work.register(ALEX, "Alex", 10)));
        await(database.submit(work -> work.save(original.withHearts(9))));
        assertInstanceOf(SQLException.class, failureOf(database.submit(work -> work.save(original.withHearts(12)))));
        assertEquals(
                9,
                await(database.submit(work -> work.players().find(ALEX)))
                        .orElseThrow()
                        .hearts());
    }

    @Test
    void tokenCannotBeRedeemedTwiceEvenWithoutPriorCheck() {
        ItemToken token = ItemToken.create(TokenType.HEART);
        await(database.submit(work -> {
            work.register(ALEX, "Alex", 10);
            UUID operation = UUID.randomUUID();
            work.history().beginOperation(operation, "TEST");
            work.tokens().issue(token, TokenOrigin.ADMIN, operation);
            work.tokens().redeem(token, ALEX, operation);
            return null;
        }));
        var second = database.submit(work -> {
            UUID operation = UUID.randomUUID();
            work.history().beginOperation(operation, "TEST");
            work.tokens().redeem(token, ALEX, operation);
            return null;
        });
        assertInstanceOf(SQLException.class, failureOf(second));
    }

    @Test
    void committedStatesArriveBeforeTheFutureCompletes() {
        List<Integer> hearts = new ArrayList<>();
        database.onCommit(states -> states.forEach(state -> hearts.add(state.hearts())));
        database.onCommit(states -> {
            throw new IllegalStateException("다른 수신자의 오류");
        });
        PlayerState created = await(database.submit(work -> work.register(ALEX, "Alex", 10)));
        await(database.submit(work -> work.save(created.withHearts(7))));
        assertEquals(List.of(10, 7), hearts);
    }

    @Test
    void workRunsInSubmissionOrder() {
        List<Integer> order = new ArrayList<>();
        List<CompletableFuture<Boolean>> futures = new ArrayList<>();
        for (int index = 0; index < 200; index++) {
            int current = index;
            futures.add(database.submit(work -> order.add(current)));
        }
        futures.forEach(future -> assertTrue(await(future)));
        assertEquals(order.stream().sorted().toList(), order);
    }

    @Test
    void fullQueueFailsFastInsteadOfGrowing() {
        database.close(Duration.ofSeconds(10));
        DatabaseOptions defaults = DatabaseOptions.DEFAULT;
        database = open(new DatabaseOptions(defaults.journalMode(), defaults.synchronous(), defaults.busyTimeout(), 1));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch running = new CountDownLatch(1);
        var blocking = database.submit(work -> {
            running.countDown();
            return awaitLatch(release);
        });
        assertTrue(awaitLatch(running));
        var queued = database.submit(work -> true);
        var rejected = database.submit(work -> true);
        assertInstanceOf(DatabaseException.class, failureOf(rejected));
        release.countDown();
        assertTrue(await(blocking));
        assertTrue(await(queued));
    }

    private static boolean awaitLatch(CountDownLatch latch) {
        try {
            return latch.await(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    void closingDrainsSubmittedWorkAndRejectsNewWork() {
        List<CompletableFuture<PlayerState>> futures = new ArrayList<>();
        for (int index = 0; index < 100; index++) {
            UUID id = new UUID(1, index);
            futures.add(database.submit(work -> work.register(id, "P" + id.getLeastSignificantBits(), 10)));
        }
        assertTrue(database.close(Duration.ofSeconds(20)));
        futures.forEach(future -> assertTrue(future.isDone() && !future.isCompletedExceptionally()));
        assertInstanceOf(DatabaseException.class, failureOf(database.submit(work -> null)));

        database = open(DatabaseOptions.DEFAULT);
        assertEquals(
                100,
                await(database.submit(work -> work.players().findTop(1_000))).size());
    }

    @Test
    void connectionUsesConfiguredSafetySettings() {
        try (var connection = new org.sqlite.SQLiteConfig().createConnection("jdbc:sqlite:" + file);
                var statement = connection.createStatement();
                var row = statement.executeQuery("PRAGMA journal_mode")) {
            assertTrue(row.next());
            assertEquals("wal", row.getString(1));
        } catch (SQLException exception) {
            throw new AssertionError(exception);
        }
    }

    @Test
    void corruptedFileIsReportedAndLeftUntouched() throws Exception {
        database.close(Duration.ofSeconds(10));
        byte[] garbage = "이 파일은 SQLite 데이터베이스가 아닙니다. ".repeat(200).getBytes();
        Files.write(file, garbage);
        assertThrows(DatabaseException.class, () -> open(DatabaseOptions.DEFAULT));
        assertArrayEquals(garbage, Files.readAllBytes(file));
    }

    @Test
    void failedOpenDoesNotLeaveThreadRunning() throws Exception {
        database.close(Duration.ofSeconds(10));
        Files.writeString(file, "x".repeat(4096));
        assertThrows(DatabaseException.class, () -> open(DatabaseOptions.DEFAULT));
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (databaseThreadAlive() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        assertFalse(databaseThreadAlive());
    }

    private static boolean databaseThreadAlive() {
        return Thread.getAllStackTraces().keySet().stream()
                .anyMatch(thread -> thread.getName().equals("lifesteal-database"));
    }
}
