package dev.lifesteal.domain;

import java.util.UUID;

/** 방향이 없는 플레이어 쌍. A가 B를 죽이든 B가 A를 죽이든 같은 쿨다운을 공유한다. */
public record PlayerPair(UUID low, UUID high) {

    public PlayerPair {
        if (low.toString().compareTo(high.toString()) >= 0) {
            throw new IllegalArgumentException("PlayerPair.of를 사용해야 합니다.");
        }
    }

    public static PlayerPair of(UUID first, UUID second) {
        if (first.equals(second)) {
            throw new IllegalArgumentException("같은 플레이어는 쌍이 될 수 없습니다: " + first);
        }
        return first.toString().compareTo(second.toString()) < 0
                ? new PlayerPair(first, second)
                : new PlayerPair(second, first);
    }
}
