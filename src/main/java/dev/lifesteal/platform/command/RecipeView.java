package dev.lifesteal.platform.command;

import dev.lifesteal.config.RecipeSettings;
import dev.lifesteal.config.Settings;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.messaging.Messages;
import java.util.Arrays;
import net.kyori.adventure.text.Component;

/** 조합법을 채팅에 3x3으로 보여 준다. 재료 이름은 각 플레이어의 게임 언어로 표시된다. */
final class RecipeView {

    private final Settings registered;
    private final ItemFactory items;
    private final Messages messages;

    /** @param registered 서버를 시작할 때 실제로 등록한 조합법 */
    RecipeView(Settings registered, ItemFactory items, Messages messages) {
        this.registered = registered;
        this.items = items;
        this.messages = messages;
    }

    void show(Reply reply) {
        if (Arrays.stream(TokenType.values()).noneMatch(registered::craftable)) {
            reply.send(Message.RECIPE_NONE);
            return;
        }
        for (TokenType type : TokenType.values()) {
            if (registered.craftable(type)) {
                RecipeSettings recipe = registered.item(type).recipe();
                reply.send(Message.RECIPE_HEADER, items.name(type));
                for (String row : recipe.shape()) {
                    reply.send(
                            Message.RECIPE_ROW,
                            slot(recipe, row.charAt(0)),
                            slot(recipe, row.charAt(1)),
                            slot(recipe, row.charAt(2)));
                }
            }
        }
    }

    private Component slot(RecipeSettings recipe, char symbol) {
        return symbol == ' '
                ? messages.render(Message.RECIPE_EMPTY_SLOT)
                : Component.translatable(recipe.ingredients().get(symbol).translationKey());
    }
}
