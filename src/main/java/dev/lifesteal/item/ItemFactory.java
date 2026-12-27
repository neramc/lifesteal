package dev.lifesteal.item;

import dev.lifesteal.config.Settings;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.messaging.Messages;
import java.util.Optional;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;

/** 토큰이 붙은 커스텀 아이템을 만들고 알아본다. */
public final class ItemFactory {

    private final Supplier<Settings> settings;
    private final Messages messages;

    public ItemFactory(Supplier<Settings> settings, Messages messages) {
        this.settings = settings;
        this.messages = messages;
    }

    public ItemStack create(ItemToken token) {
        ItemStack item = template(token.type());
        item.editPersistentDataContainer(container -> TokenTag.write(container, token));
        return item;
    }

    /** 토큰이 없는 견본. 조합 결과 칸에만 놓이고, 꺼내는 순간 토큰이 있는 아이템으로 바뀐다. */
    ItemStack template(TokenType type) {
        ItemStack item = ItemStack.of(settings.get().item(type).material());
        item.editMeta(meta -> {
            meta.itemName(name(type));
            meta.lore(messages.lines(
                    switch (type) {
                        case HEART -> Message.HEART_LORE;
                        case REVIVE_BEACON -> Message.REVIVE_BEACON_LORE;
                    }));
            meta.setEnchantmentGlintOverride(true);
            // 아이템 하나가 토큰 하나다. 겹치면 토큰이 사라지므로 항상 한 칸에 하나만 둔다.
            meta.setMaxStackSize(1);
            TokenTag.writeType(meta.getPersistentDataContainer(), type);
        });
        return item;
    }

    public Component name(TokenType type) {
        return messages.render(
                switch (type) {
                    case HEART -> Message.HEART_NAME;
                    case REVIVE_BEACON -> Message.REVIVE_BEACON_NAME;
                });
    }

    public static Optional<ItemToken> token(ItemStack item) {
        return isEmpty(item) ? Optional.empty() : TokenTag.token(item.getPersistentDataContainer());
    }

    public static Optional<TokenType> type(ItemStack item) {
        return isEmpty(item) ? Optional.empty() : TokenTag.type(item.getPersistentDataContainer());
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.isEmpty();
    }
}
