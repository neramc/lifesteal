package dev.lifesteal.persistence;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import org.slf4j.Logger;

/** 스키마 버전을 확인하고 부족한 마이그레이션을 트랜잭션 하나로 적용한다. 기존 데이터를 초기화하지 않는다. */
final class SchemaMigrator {

    private static final String CREATE_VERSION_TABLE = """
            CREATE TABLE IF NOT EXISTS schema_migrations (
                version    INTEGER NOT NULL PRIMARY KEY,
                name       TEXT    NOT NULL,
                checksum   TEXT    NOT NULL,
                applied_at INTEGER NOT NULL
            ) STRICT
            """;

    private final Path file;
    private final List<Migration> migrations;
    private final Logger logger;

    SchemaMigrator(Path file, List<Migration> migrations, Logger logger) {
        this.file = file;
        this.migrations = migrations;
        this.logger = logger;
    }

    void migrate(Connection connection, long now) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(CREATE_VERSION_TABLE);
        }
        SortedMap<Integer, String> applied = appliedChecksums(connection);
        verify(applied);
        List<Migration> pending = migrations.stream()
                .filter(migration -> !applied.containsKey(migration.version()))
                .toList();
        if (pending.isEmpty()) {
            return;
        }
        if (!applied.isEmpty()) {
            backup(connection, applied.lastKey(), now);
        }
        Transactions.run(connection, () -> {
            for (Migration migration : pending) {
                apply(connection, migration, now);
            }
            verifyForeignKeys(connection);
            return null;
        });
        logger.info("데이터베이스 스키마를 버전 {}(으)로 준비했습니다.", pending.getLast().version());
    }

    private void verify(SortedMap<Integer, String> applied) {
        int newest = migrations.getLast().version();
        if (!applied.isEmpty() && applied.lastKey() > newest) {
            throw new DatabaseException("데이터베이스 스키마(버전 " + applied.lastKey() + ")가 이 플러그인이 지원하는 버전(" + newest
                    + ")보다 새롭습니다. 플러그인을 업데이트하세요.");
        }
        for (Migration migration : migrations) {
            String checksum = applied.get(migration.version());
            if (checksum != null && !checksum.equals(migration.checksum())) {
                throw new DatabaseException("이미 적용된 마이그레이션 V" + migration.version() + "의 내용이 다릅니다. 데이터 보호를 위해 중단합니다.");
            }
        }
    }

    private void backup(Connection connection, int version, long now) throws SQLException {
        Path backup = file.resolveSibling(file.getFileName() + ".v" + version + "-" + now + ".backup");
        if (Files.exists(backup)) {
            throw new DatabaseException("백업 파일이 이미 있습니다: " + backup);
        }
        try (PreparedStatement statement = connection.prepareStatement("VACUUM INTO ?")) {
            statement.setString(1, backup.toString());
            statement.execute();
        }
        logger.info("스키마 변경 전에 데이터베이스를 백업했습니다: {}", backup);
    }

    private static void apply(Connection connection, Migration migration, long now) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : migration.statements()) {
                statement.execute(sql);
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schema_migrations (version, name, checksum, applied_at) VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, migration.version());
            statement.setString(2, migration.name());
            statement.setString(3, migration.checksum());
            statement.setLong(4, now);
            statement.executeUpdate();
        }
    }

    private static void verifyForeignKeys(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet violations = statement.executeQuery("PRAGMA foreign_key_check")) {
            if (violations.next()) {
                throw new DatabaseException("마이그레이션 후 외래 키 위반이 발견되었습니다: " + violations.getString(1));
            }
        }
    }

    private static SortedMap<Integer, String> appliedChecksums(Connection connection) throws SQLException {
        SortedMap<Integer, String> applied = new TreeMap<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT version, checksum FROM schema_migrations")) {
            while (rows.next()) {
                applied.put(rows.getInt(1), rows.getString(2));
            }
        }
        return applied;
    }
}
