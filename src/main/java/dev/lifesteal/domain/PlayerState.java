package dev.lifesteal.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * 플레이어의 영속 상태 스냅샷. {@code version}은 저장할 때마다 증가하며, 늦게 도착한 오래된 스냅샷을 버리는 기준이다.
 *
 * @param revivalPending 부활이 확정되었지만 아직 온라인 상태의 플레이어에게 적용되지 않았는지 여부
 */
public record PlayerState(
        UUID id,
        String name,
        int hearts,
        boolean eliminated,
        boolean revivalPending,
        PlayerStatistics statistics,
        long version) {

    public PlayerState {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(statistics, "statistics");
        if (hearts < 0) {
            throw new IllegalArgumentException("하트는 음수가 될 수 없습니다: " + hearts);
        }
        if (eliminated && hearts != 0) {
            throw new IllegalArgumentException("탈락한 플레이어의 하트는 0이어야 합니다: " + hearts);
        }
    }

    public static PlayerState fresh(UUID id, String name, int startingHearts) {
        return new PlayerState(id, name, startingHearts, false, false, PlayerStatistics.NONE, 0);
    }

    public PlayerState withName(String newName) {
        return new PlayerState(id, newName, hearts, eliminated, revivalPending, statistics, version);
    }

    public PlayerState withHearts(int newHearts) {
        return new PlayerState(id, name, newHearts, eliminated, revivalPending, statistics, version);
    }

    public PlayerState withStatistics(PlayerStatistics newStatistics) {
        return new PlayerState(id, name, hearts, eliminated, revivalPending, newStatistics, version);
    }

    public PlayerState withVersion(long newVersion) {
        return new PlayerState(id, name, hearts, eliminated, revivalPending, statistics, newVersion);
    }

    /** 하트를 모두 잃어 탈락한 상태. 적용 전이던 부활은 취소된다. */
    public PlayerState eliminate() {
        return new PlayerState(id, name, 0, true, false, statistics.plusElimination(), version);
    }

    public PlayerState revive(int restoredHearts) {
        return new PlayerState(id, name, restoredHearts, false, true, statistics.plusRevival(), version);
    }

    public PlayerState revivalApplied() {
        return new PlayerState(id, name, hearts, eliminated, false, statistics, version);
    }
}
