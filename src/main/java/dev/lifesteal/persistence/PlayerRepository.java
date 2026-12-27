package dev.lifesteal.persistence;

import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.PlayerStatistics;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code players} 테이블 접근. */
public final class PlayerRepository {

    private static final String COLUMNS = "uuid, name, hearts, eliminated, revival_pending, kills, deaths, "
            + "hearts_gained, hearts_lost, withdrawals, revivals, eliminations, version";

    private final Connection connection;
    private final long now;

    PlayerRepository(Connection connection, long now) {
        this.connection = connection;
        this.now = now;
    }

    public Optional<PlayerState> find(UUID id) throws SQLException {
        return findOne("SELECT " + COLUMNS + " FROM players WHERE uuid = ?", id.toString());
    }

    /** 이름은 바뀌거나 재사용될 수 있으므로 가장 최근에 접속한 플레이어를 고른다. */
    public Optional<PlayerState> findByName(String name) throws SQLException {
        return findOne(
                "SELECT " + COLUMNS + " FROM players WHERE name = ? COLLATE NOCASE ORDER BY last_seen_at DESC LIMIT 1",
                name);
    }

    /** 하트, 처치, 적은 사망, 이름, UUID 순으로 정렬한다. */
    public List<PlayerState> findTop(int limit) throws SQLException {
        return findMany(
                "SELECT " + COLUMNS
                        + " FROM players ORDER BY hearts DESC, kills DESC, deaths, name COLLATE NOCASE, uuid LIMIT ?",
                limit);
    }

    public List<PlayerState> findEliminated(int limit) throws SQLException {
        return findMany(
                "SELECT " + COLUMNS + " FROM players WHERE eliminated = 1 ORDER BY last_seen_at DESC, uuid LIMIT ?",
                limit);
    }

    /** 마지막 접속 정보를 갱신한다. 하트 상태가 아니므로 버전은 올리지 않는다. */
    public void recordSeen(UUID id, String name) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("UPDATE players SET name = ?, last_seen_at = ? WHERE uuid = ?")) {
            statement.setString(1, name);
            statement.setLong(2, now);
            statement.setString(3, id.toString());
            statement.executeUpdate();
        }
    }

    PlayerState insert(PlayerState state) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO players (uuid, name, hearts, version, first_seen_at, last_seen_at) VALUES (?, ?, ?, 1, ?, ?)")) {
            statement.setString(1, state.id().toString());
            statement.setString(2, state.name());
            statement.setInt(3, state.hearts());
            statement.setLong(4, now);
            statement.setLong(5, now);
            statement.executeUpdate();
        }
        return state.withVersion(1);
    }

    PlayerState update(PlayerState state) throws SQLException {
        PlayerStatistics statistics = state.statistics();
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE players
                SET hearts = ?, eliminated = ?, revival_pending = ?, kills = ?, deaths = ?, hearts_gained = ?,
                    hearts_lost = ?, withdrawals = ?, revivals = ?, eliminations = ?, version = version + 1
                WHERE uuid = ? AND version = ?
                """)) {
            statement.setInt(1, state.hearts());
            statement.setBoolean(2, state.eliminated());
            statement.setBoolean(3, state.revivalPending());
            statement.setInt(4, statistics.kills());
            statement.setInt(5, statistics.deaths());
            statement.setInt(6, statistics.heartsGained());
            statement.setInt(7, statistics.heartsLost());
            statement.setInt(8, statistics.withdrawals());
            statement.setInt(9, statistics.revivals());
            statement.setInt(10, statistics.eliminations());
            statement.setString(11, state.id().toString());
            statement.setLong(12, state.version());
            if (statement.executeUpdate() != 1) {
                throw new SQLException("플레이어 상태가 이미 변경되었습니다: " + state.id() + " (버전 " + state.version() + ")");
            }
        }
        return state.withVersion(state.version() + 1);
    }

    private Optional<PlayerState> findOne(String sql, String parameter) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, parameter);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    private List<PlayerState> findMany(String sql, int limit) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet row = statement.executeQuery()) {
                List<PlayerState> result = new ArrayList<>();
                while (row.next()) {
                    result.add(map(row));
                }
                return List.copyOf(result);
            }
        }
    }

    private static PlayerState map(ResultSet row) throws SQLException {
        return new PlayerState(
                UUID.fromString(row.getString("uuid")),
                row.getString("name"),
                row.getInt("hearts"),
                row.getBoolean("eliminated"),
                row.getBoolean("revival_pending"),
                new PlayerStatistics(
                        row.getInt("kills"),
                        row.getInt("deaths"),
                        row.getInt("hearts_gained"),
                        row.getInt("hearts_lost"),
                        row.getInt("withdrawals"),
                        row.getInt("revivals"),
                        row.getInt("eliminations")),
                row.getLong("version"));
    }
}
