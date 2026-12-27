package dev.lifesteal.persistence;

import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenOrigin;
import dev.lifesteal.domain.TokenType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** 일회용 아이템 토큰과 미수령 배송 접근. */
public final class TokenRepository {

    private final Connection connection;
    private final long now;

    TokenRepository(Connection connection, long now) {
        this.connection = connection;
        this.now = now;
    }

    /** 토큰의 현재 상태. */
    public enum Status {
        UNKNOWN,
        ISSUED,
        REDEEMED
    }

    public void issue(ItemToken token, TokenOrigin origin, UUID operationId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO item_tokens (id, type, origin, issued_operation_id, issued_at) VALUES (?, ?, ?, ?, ?)")) {
            statement.setString(1, token.id().toString());
            statement.setString(2, token.type().name());
            statement.setString(3, origin.name());
            statement.setString(4, operationId.toString());
            statement.setLong(5, now);
            statement.executeUpdate();
        }
    }

    /** 종류가 다르면 {@link Status#UNKNOWN}이다. */
    public Status status(ItemToken token) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT status FROM item_tokens WHERE id = ? AND type = ?")) {
            statement.setString(1, token.id().toString());
            statement.setString(2, token.type().name());
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Status.valueOf(row.getString(1)) : Status.UNKNOWN;
            }
        }
    }

    /** 사용되지 않은 토큰만 사용 처리하고, 남아 있던 배송도 함께 닫는다. 이미 사용되었으면 예외로 롤백한다. */
    public void redeem(ItemToken token, UUID redeemer, UUID operationId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE item_tokens
                SET status = 'REDEEMED', redeemed_by = ?, redeemed_operation_id = ?, redeemed_at = ?
                WHERE id = ? AND type = ? AND status = 'ISSUED'
                """)) {
            statement.setString(1, redeemer.toString());
            statement.setString(2, operationId.toString());
            statement.setLong(3, now);
            statement.setString(4, token.id().toString());
            statement.setString(5, token.type().name());
            if (statement.executeUpdate() != 1) {
                throw new SQLException("사용할 수 없는 토큰입니다: " + token.id());
            }
        }
        closeDelivery(token.id());
    }

    public void addDelivery(ItemToken token, UUID recipient) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO pending_deliveries (token_id, recipient_uuid, created_at) VALUES (?, ?, ?)")) {
            statement.setString(1, token.id().toString());
            statement.setString(2, recipient.toString());
            statement.setLong(3, now);
            statement.executeUpdate();
        }
    }

    public List<ItemToken> openDeliveries(UUID recipient, int limit) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT token.id, token.type
                FROM pending_deliveries delivery
                JOIN item_tokens token ON token.id = delivery.token_id
                WHERE delivery.recipient_uuid = ? AND delivery.delivered_at IS NULL AND token.status = 'ISSUED'
                ORDER BY delivery.created_at, token.id
                LIMIT ?
                """)) {
            statement.setString(1, recipient.toString());
            statement.setInt(2, limit);
            try (ResultSet row = statement.executeQuery()) {
                List<ItemToken> result = new ArrayList<>();
                while (row.next()) {
                    result.add(new ItemToken(UUID.fromString(row.getString(1)), TokenType.valueOf(row.getString(2))));
                }
                return List.copyOf(result);
            }
        }
    }

    public void closeDeliveries(Collection<UUID> tokenIds) throws SQLException {
        for (UUID tokenId : tokenIds) {
            closeDelivery(tokenId);
        }
    }

    private void closeDelivery(UUID tokenId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE pending_deliveries SET delivered_at = ? WHERE token_id = ? AND delivered_at IS NULL")) {
            statement.setLong(1, now);
            statement.setString(2, tokenId.toString());
            statement.executeUpdate();
        }
    }
}
