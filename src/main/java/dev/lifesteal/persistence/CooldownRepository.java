package dev.lifesteal.persistence;

import dev.lifesteal.domain.PlayerPair;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.OptionalLong;

/** 플레이어 쌍의 마지막 하트 이동 시각. 만료 시각이 아니라 발생 시각을 저장해 설정 변경이 즉시 반영된다. */
public final class CooldownRepository {

    private final Connection connection;

    CooldownRepository(Connection connection) {
        this.connection = connection;
    }

    public OptionalLong lastTransfer(PlayerPair pair) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT last_transfer_at FROM pair_cooldowns WHERE low_uuid = ? AND high_uuid = ?")) {
            statement.setString(1, pair.low().toString());
            statement.setString(2, pair.high().toString());
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? OptionalLong.of(row.getLong(1)) : OptionalLong.empty();
            }
        }
    }

    public void recordTransfer(PlayerPair pair, long at) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO pair_cooldowns (low_uuid, high_uuid, last_transfer_at) VALUES (?, ?, ?)
                ON CONFLICT (low_uuid, high_uuid) DO UPDATE SET last_transfer_at = excluded.last_transfer_at
                """)) {
            statement.setString(1, pair.low().toString());
            statement.setString(2, pair.high().toString());
            statement.setLong(3, at);
            statement.executeUpdate();
        }
    }
}
