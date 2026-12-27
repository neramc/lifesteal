package dev.lifesteal.config;

import dev.lifesteal.domain.CombatRules;
import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.persistence.DatabaseOptions;
import org.bukkit.GameMode;

/** 검증을 통과한 {@code config.yml}의 불변 스냅샷. */
public record Settings(
        String language,
        GameRules rules,
        CombatRules combat,
        GameMode eliminatedGameMode,
        SpawnSettings revivalSpawn,
        ItemSettings heartItem,
        ItemSettings reviveBeacon,
        EffectSettings effects,
        DatabaseOptions database) {

    public ItemSettings item(TokenType type) {
        return switch (type) {
            case HEART -> heartItem;
            case REVIVE_BEACON -> reviveBeacon;
        };
    }

    /** 이 종류의 아이템을 제작할 수 있는지 여부. */
    public boolean craftable(TokenType type) {
        boolean enabled = switch (type) {
            case HEART -> rules.heartItemEnabled();
            case REVIVE_BEACON -> rules.revivalEnabled() && rules.reviveBeaconEnabled();
        };
        return enabled && item(type).recipe().enabled();
    }

    /** 서버를 다시 시작해야 적용되는 항목이 달라졌는지 여부. */
    public boolean requiresRestart(Settings next) {
        if (!database.equals(next.database)) {
            return true;
        }
        for (TokenType type : TokenType.values()) {
            if (craftable(type) != next.craftable(type)
                    || !item(type).equals(next.item(type)) && next.craftable(type)) {
                return true;
            }
        }
        return false;
    }
}
