package dev.lifesteal.config;

import org.bukkit.Material;

/** 커스텀 아이템의 겉모습과 조합법. 이름과 설명은 메시지 파일에 있다. */
public record ItemSettings(Material material, RecipeSettings recipe) {}
