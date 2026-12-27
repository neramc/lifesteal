package dev.lifesteal.domain;

import java.util.Objects;
import java.util.UUID;

/** 물리 아이템 하나와 1:1로 대응하는 고유 식별자. 가치는 아이템이 아니라 DB의 토큰 상태에 있다. */
public record ItemToken(UUID id, TokenType type) {

    public ItemToken {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
    }

    public static ItemToken create(TokenType type) {
        return new ItemToken(UUID.randomUUID(), type);
    }
}
