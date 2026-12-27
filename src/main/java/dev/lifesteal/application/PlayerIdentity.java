package dev.lifesteal.application;

import java.util.Objects;
import java.util.UUID;

/** 스레드 경계를 넘길 수 있는 플레이어 식별 정보. 판단 기준은 항상 UUID이고 이름은 표시용이다. */
public record PlayerIdentity(UUID id, String name) {

    public PlayerIdentity {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
    }
}
