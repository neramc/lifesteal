package dev.lifesteal.config;

import java.util.List;
import java.util.Map;
import org.bukkit.Material;

/**
 * 3x3 조합법.
 *
 * @param shape 세 글자씩 세 줄. 공백은 빈칸이다.
 * @param ingredients {@code shape}에 쓰인 모든 기호의 재료
 */
public record RecipeSettings(boolean enabled, List<String> shape, Map<Character, Material> ingredients) {

    public RecipeSettings {
        shape = List.copyOf(shape);
        ingredients = Map.copyOf(ingredients);
    }
}
