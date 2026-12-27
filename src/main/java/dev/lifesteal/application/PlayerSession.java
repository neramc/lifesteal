package dev.lifesteal.application;

import dev.lifesteal.domain.PlayerState;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** 접속 한 번 동안만 존재하는 메모리 상태. Bukkit 객체를 보관하지 않으며 여러 스레드에서 접근할 수 있다. */
public final class PlayerSession {

    /** 마지막 PvP 피해의 상대와 시각({@link System#nanoTime()} 기준). */
    record Hit(PlayerIdentity opponent, long at) {}

    private final PlayerIdentity player;
    private final AtomicReference<PlayerState> state = new AtomicReference<>();
    private final AtomicBoolean deathHandled = new AtomicBoolean();
    private final AtomicBoolean revivalStarted = new AtomicBoolean();
    private final Set<UUID> tokensInUse = ConcurrentHashMap.newKeySet();
    private final Set<UUID> tokensDelivered = ConcurrentHashMap.newKeySet();
    final AtomicReference<Hit> received = new AtomicReference<>();
    final AtomicReference<Hit> dealt = new AtomicReference<>();

    PlayerSession(PlayerIdentity player) {
        this.player = player;
    }

    public PlayerIdentity player() {
        return player;
    }

    /** 마지막으로 커밋된 상태. 접속 직후 아직 불러오지 못했으면 비어 있다. */
    public Optional<PlayerState> state() {
        return Optional.ofNullable(state.get());
    }

    void publish(PlayerState next) {
        state.accumulateAndGet(
                next, (current, given) -> current == null || given.version() > current.version() ? given : current);
    }

    /** 이번 생명의 사망 처리를 시작한다. 리스폰하기 전에 다시 호출하면 {@code false}다. */
    public boolean beginDeath() {
        return deathHandled.compareAndSet(false, true);
    }

    /** 플레이어가 살아 있음이 확인되면 호출한다. */
    public void markAlive() {
        deathHandled.set(false);
    }

    /** 같은 아이템의 연속 클릭을 막는다. 최종 보장은 DB의 토큰 상태가 한다. */
    public boolean beginUse(UUID tokenId) {
        return tokensInUse.add(tokenId);
    }

    public void endUse(UUID tokenId) {
        tokensInUse.remove(tokenId);
    }

    /**
     * 토큰의 물리 아이템을 만들 권리를 얻는다. 이 접속에서 이미 만들었다면 {@code false}다. 배송 완료가 커밋되기 전에 다시
     * 수령해도 같은 토큰의 아이템이 두 개 생기지 않게 한다.
     */
    public boolean beginDelivery(UUID tokenId) {
        return tokensDelivered.add(tokenId);
    }

    /** 커밋을 기다리는 동안 부활을 두 번 적용하지 않게 한다. */
    public boolean beginRevival() {
        return revivalStarted.compareAndSet(false, true);
    }

    /** 부활 적용이 커밋되면 호출한다. 다시 탈락하고 부활할 수 있다. */
    public void endRevival() {
        revivalStarted.set(false);
    }
}
