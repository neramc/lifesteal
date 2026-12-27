package dev.lifesteal.persistence;

import dev.lifesteal.domain.HeartChange;
import dev.lifesteal.domain.PlayerState;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 트랜잭션 하나에서 사용할 수 있는 저장소 모음. {@link Database.Work} 밖으로 내보내면 안 된다.
 */
public final class UnitOfWork {

    private final long now;
    private final PlayerRepository players;
    private final TokenRepository tokens;
    private final HistoryRepository history;
    private final CooldownRepository cooldowns;
    private final Map<UUID, PlayerState> changed = new LinkedHashMap<>();

    UnitOfWork(Connection connection, long now) {
        this.now = now;
        this.players = new PlayerRepository(connection, now);
        this.tokens = new TokenRepository(connection, now);
        this.history = new HistoryRepository(connection, now);
        this.cooldowns = new CooldownRepository(connection);
    }

    /** 이 트랜잭션의 기준 시각(epoch millis). */
    public long now() {
        return now;
    }

    public PlayerRepository players() {
        return players;
    }

    public TokenRepository tokens() {
        return tokens;
    }

    public HistoryRepository history() {
        return history;
    }

    public CooldownRepository cooldowns() {
        return cooldowns;
    }

    /** 새 플레이어를 등록하고 시작 하트를 원장에 기록한다. */
    public PlayerState register(UUID id, String name, int startingHearts) throws SQLException {
        PlayerState created = players.insert(PlayerState.fresh(id, name, startingHearts));
        UUID operation = UUID.randomUUID();
        history.beginOperation(operation, HeartChange.INITIAL.name());
        history.recordHeartChange(operation, id, null, HeartChange.INITIAL, startingHearts, startingHearts);
        changed.put(id, created);
        return created;
    }

    /** 상태를 저장하고 버전을 올린다. 커밋되면 변경된 상태로 알려진다. */
    public PlayerState save(PlayerState state) throws SQLException {
        PlayerState saved = players.update(state);
        changed.put(saved.id(), saved);
        return saved;
    }

    Collection<PlayerState> changedPlayers() {
        return List.copyOf(changed.values());
    }
}
