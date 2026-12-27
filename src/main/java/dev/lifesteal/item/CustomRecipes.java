package dev.lifesteal.item;

import dev.lifesteal.config.RecipeSettings;
import dev.lifesteal.config.Settings;
import dev.lifesteal.domain.TokenType;
import java.util.Locale;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.inventory.ShapedRecipe;

/**
 * 커스텀 아이템 조합법을 등록한다. 조합법 목록은 모든 리전이 함께 읽으므로 리전이 돌기 전인 서버 시작 단계에서 한 번만 바꾼다.
 */
public final class CustomRecipes {

    private CustomRecipes() {}

    public static void register(Server server, Settings settings, ItemFactory items) {
        for (TokenType type : TokenType.values()) {
            if (settings.craftable(type)) {
                server.addRecipe(recipe(type, settings.item(type).recipe(), items));
            }
        }
    }

    private static ShapedRecipe recipe(TokenType type, RecipeSettings settings, ItemFactory items) {
        NamespacedKey key = new NamespacedKey("lifesteal", type.name().toLowerCase(Locale.ROOT));
        ShapedRecipe recipe = new ShapedRecipe(key, items.template(type));
        recipe.shape(settings.shape().toArray(String[]::new));
        settings.ingredients().forEach(recipe::setIngredient);
        return recipe;
    }
}
