package dev.lifesteal.persistence;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.support.MutableClock;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

@Tag("sqlite")
class SchemaMigratorTest {

    private static final UUID ALEX = new UUID(0, 1);

    private static final Migration ADD_TITLE = new Migration(2, "add_title", """
            -- 주석의 세미콜론; 은 문장을 나누지 않는다.
            ALTER TABLE players ADD COLUMN title TEXT NOT NULL DEFAULT '';
            CREATE INDEX idx_players_title ON players (title);
            """);

    @TempDir
    Path directory;

    private Path file;

    @BeforeEach
    void prepareFile() {
        file = directory.resolve("lifesteal.db");
    }

    private Database open(List<Migration> migrations) {
        return Database.open(
                file,
                DatabaseOptions.DEFAULT,
                new MutableClock(),
                migrations,
                LoggerFactory.getLogger(SchemaMigratorTest.class));
    }

    private static List<Migration> with(Migration... additional) {
        List<Migration> migrations = new ArrayList<>(Migration.ALL);
        migrations.addAll(List.of(additional));
        return migrations;
    }

    private void createVersionOneWithPlayer() {
        Database database = open(Migration.ALL);
        await(database.submit(work -> work.register(ALEX, "Alex", 7)));
        close(database);
    }

    private static void close(Database database) {
        assertTrue(database.close(Duration.ofSeconds(10)));
    }

    private static PlayerState alex(Database database) {
        return await(database.submit(work -> work.players().find(ALEX))).orElseThrow();
    }

    private List<Path> backups() throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(path -> path.toString().endsWith(".backup")).toList();
        }
    }

    @Test
    void migrationVersionsAreContiguous() {
        for (int index = 0; index < Migration.ALL.size(); index++) {
            assertEquals(index + 1, Migration.ALL.get(index).version());
        }
    }

    @Test
    void reopeningDoesNotReapplyOrBackUp() throws IOException {
        createVersionOneWithPlayer();
        Database database = open(Migration.ALL);
        assertEquals(7, alex(database).hearts());
        close(database);
        assertEquals(List.of(), backups());
    }

    @Test
    void upgradeKeepsDataAndLeavesUsableBackup() throws IOException {
        createVersionOneWithPlayer();
        Database upgraded = open(with(ADD_TITLE));
        assertEquals(7, alex(upgraded).hearts());
        close(upgraded);

        assertEquals(1, backups().size());
        file = backups().getFirst();
        Database restored = open(Migration.ALL);
        assertEquals(7, alex(restored).hearts());
        close(restored);
    }

    @Test
    void failedUpgradeRollsBackCompletelyAndOldVersionStillOpens() {
        createVersionOneWithPlayer();
        Migration broken = new Migration(3, "broken", "DELETE FROM heart_transactions; DELETE FROM missing_table;");
        assertThrows(DatabaseException.class, () -> open(with(ADD_TITLE, broken)));

        Database database = open(Migration.ALL);
        assertEquals(7, alex(database).hearts());
        close(database);
    }

    @Test
    void newerSchemaIsRefused() {
        Database upgraded = open(with(ADD_TITLE));
        close(upgraded);
        DatabaseException refused = assertThrows(DatabaseException.class, () -> open(Migration.ALL));
        assertTrue(refused.getMessage().contains("새롭습니다"));
    }

    @Test
    void editedMigrationIsRefused() {
        createVersionOneWithPlayer();
        Migration edited =
                new Migration(1, "initial_schema", Migration.ALL.getFirst().sql() + "\n-- 변경");
        assertThrows(DatabaseException.class, () -> open(List.of(edited)));
    }

    @Test
    void lineEndingsDoNotChangeTheChecksum() {
        Migration original = Migration.ALL.getFirst();
        Migration windows = new Migration(1, original.name(), original.sql().replace("\n", "\r\n"));
        assertEquals(original.checksum(), windows.checksum());
    }

    @Test
    void unrelatedDatabaseIsNotOverwritten() throws Exception {
        try (var connection = new org.sqlite.SQLiteConfig().createConnection("jdbc:sqlite:" + file);
                var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE players (id INTEGER)");
            statement.execute("INSERT INTO players VALUES (42)");
        }
        assertThrows(DatabaseException.class, () -> open(Migration.ALL));
        try (var connection = new org.sqlite.SQLiteConfig().createConnection("jdbc:sqlite:" + file);
                var statement = connection.createStatement();
                var row = statement.executeQuery("SELECT id FROM players")) {
            assertTrue(row.next());
            assertEquals(42, row.getInt(1));
        }
    }
}
