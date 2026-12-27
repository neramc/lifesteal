package dev.lifesteal.application;

import dev.lifesteal.domain.CombatRules;
import dev.lifesteal.domain.GameRules;
import dev.lifesteal.persistence.Database;
import java.util.function.Supplier;

/** 서버 연동 계층에 넘기는 서비스 묶음. */
public record GameServices(
        SessionRegistry sessions,
        HeartService hearts,
        TransferService transfers,
        RevivalService revivals,
        ItemService items,
        LeaderboardService leaderboard,
        CombatService combat) {

    public static GameServices create(Database database, Supplier<GameRules> rules, Supplier<CombatRules> combat) {
        return new GameServices(
                new SessionRegistry(),
                new HeartService(database, rules),
                new TransferService(database, rules),
                new RevivalService(database, rules),
                new ItemService(database),
                new LeaderboardService(database),
                new CombatService(combat, System::nanoTime));
    }
}
