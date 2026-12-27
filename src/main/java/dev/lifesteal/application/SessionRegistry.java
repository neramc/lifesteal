package dev.lifesteal.application;

import dev.lifesteal.domain.PlayerState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** 접속 중인 플레이어의 세션. 퇴장하면 제거되므로 크기는 접속자 수를 넘지 않는다. */
public final class SessionRegistry {

    private final ConcurrentMap<UUID, PlayerSession> sessions = new ConcurrentHashMap<>();

    public PlayerSession open(PlayerIdentity player) {
        PlayerSession session = new PlayerSession(player);
        sessions.put(player.id(), session);
        return session;
    }

    /** 재접속으로 새 세션이 이미 열렸다면 새 세션은 건드리지 않는다. */
    public void close(PlayerSession session) {
        sessions.remove(session.player().id(), session);
    }

    public Optional<PlayerSession> find(UUID id) {
        return Optional.ofNullable(sessions.get(id));
    }

    public Collection<PlayerSession> all() {
        return List.copyOf(sessions.values());
    }

    /** 커밋된 상태를 접속 중인 플레이어에게만 반영한다. 더 오래된 버전은 무시한다. */
    public void publish(PlayerState state) {
        PlayerSession session = sessions.get(state.id());
        if (session != null) {
            session.publish(state);
        }
    }
}
