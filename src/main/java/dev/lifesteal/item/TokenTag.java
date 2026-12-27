package dev.lifesteal.item;

import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import io.papermc.paper.persistence.PersistentDataContainerView;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** 아이템의 PDC에 토큰을 쓰고 읽는다. 이름, 설명, 재료는 식별에 사용하지 않는다. */
public final class TokenTag {

    static final NamespacedKey TYPE = new NamespacedKey("lifesteal", "item_type");
    static final NamespacedKey TOKEN = new NamespacedKey("lifesteal", "token");

    private TokenTag() {}

    public static void write(PersistentDataContainer container, ItemToken token) {
        writeType(container, token.type());
        container.set(TOKEN, PersistentDataType.STRING, token.id().toString());
    }

    /** 조합 결과를 미리 보여 주는 견본에 쓴다. 토큰이 없으므로 사용할 수 없다. */
    public static void writeType(PersistentDataContainer container, TokenType type) {
        container.set(TYPE, PersistentDataType.STRING, type.name());
    }

    /** 이 플러그인이 만든 아이템이면 종류를 반환한다. 토큰이 없는 견본도 포함한다. */
    public static Optional<TokenType> type(PersistentDataContainerView container) {
        String name = read(container, TYPE);
        for (TokenType type : TokenType.values()) {
            if (type.name().equals(name)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }

    /** 종류와 토큰이 모두 올바를 때만 반환한다. */
    public static Optional<ItemToken> token(PersistentDataContainerView container) {
        String id = read(container, TOKEN);
        if (id == null) {
            return Optional.empty();
        }
        try {
            UUID parsed = UUID.fromString(id);
            return type(container).map(type -> new ItemToken(parsed, type));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static String read(PersistentDataContainerView container, NamespacedKey key) {
        return container.has(key, PersistentDataType.STRING) ? container.get(key, PersistentDataType.STRING) : null;
    }
}
