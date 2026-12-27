package dev.lifesteal.persistence;

import dev.lifesteal.domain.HeartChange;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/** 작업 식별자, 하트 원장, 탈락과 부활 기록. 추가만 하고 수정하지 않는다(부활 적용 시각 제외). */
public final class HistoryRepository {

    private final Connection connection;
    private final long now;

    HistoryRepository(Connection connection, long now) {
        this.connection = connection;
        this.now = now;
    }

    /**
     * 작업 식별자를 등록한다.
     *
     * @return 이미 처리된 작업이면 {@code false}
     */
    public boolean beginOperation(UUID operationId, String kind) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO operations (id, kind, created_at) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING")) {
            statement.setString(1, operationId.toString());
            statement.setString(2, kind);
            statement.setLong(3, now);
            return statement.executeUpdate() == 1;
        }
    }

    public void recordHeartChange(
            UUID operationId, UUID playerId, UUID counterpartId, HeartChange reason, int delta, int balanceAfter)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO heart_transactions
                    (operation_id, player_uuid, counterpart_uuid, reason, delta, balance_after, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, operationId.toString());
            statement.setString(2, playerId.toString());
            statement.setString(3, text(counterpartId));
            statement.setString(4, reason.name());
            statement.setInt(5, delta);
            statement.setInt(6, balanceAfter);
            statement.setLong(7, now);
            statement.executeUpdate();
        }
    }

    public void recordElimination(UUID operationId, UUID playerId, UUID killerId, String cause) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO eliminations (operation_id, player_uuid, killer_uuid, cause, created_at) VALUES (?, ?, ?, ?, ?)")) {
            statement.setString(1, operationId.toString());
            statement.setString(2, playerId.toString());
            statement.setString(3, text(killerId));
            statement.setString(4, cause);
            statement.setLong(5, now);
            statement.executeUpdate();
        }
    }

    /**
     * @param actorId 관리자 콘솔이면 {@code null}
     * @param tokenId 관리자 명령이면 {@code null}
     */
    public void recordRevival(UUID operationId, UUID targetId, UUID actorId, UUID tokenId, int hearts)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO revivals (operation_id, target_uuid, actor_uuid, token_id, hearts, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, operationId.toString());
            statement.setString(2, targetId.toString());
            statement.setString(3, text(actorId));
            statement.setString(4, text(tokenId));
            statement.setInt(5, hearts);
            statement.setLong(6, now);
            statement.executeUpdate();
        }
    }

    public void markRevivalsApplied(UUID targetId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE revivals SET applied_at = ? WHERE target_uuid = ? AND applied_at IS NULL")) {
            statement.setLong(1, now);
            statement.setString(2, targetId.toString());
            statement.executeUpdate();
        }
    }

    private static String text(UUID id) {
        return id == null ? null : id.toString();
    }
}
