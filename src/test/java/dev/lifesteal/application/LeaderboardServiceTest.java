package dev.lifesteal.application;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.support.TestGame;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("sqlite")
class LeaderboardServiceTest {

    @TempDir
    Path directory;

    private TestGame game;

    @BeforeEach
    void open() {
        game = new TestGame(directory);
    }

    @AfterEach
    void close() {
        game.close();
    }

    private List<String> names() {
        return await(game.leaderboard.top()).stream().map(PlayerState::name).toList();
    }

    @Test
    void ordersByHeartsThenKillsThenFewerDeathsThenName() {
        PlayerIdentity beta = game.join("beta");
        PlayerIdentity alpha = game.join("Alpha");
        PlayerIdentity killer = game.join("Killer");
        PlayerIdentity victim = game.join("Victim");
        game.kill(victim, killer);
        game.setHearts(killer, 10);
        game.setHearts(victim, 10);
        game.join("Rich", 15);
        assertEquals(List.of("Rich", "Killer", "Alpha", "beta", "Victim"), names());
        assertEquals(10, game.state(alpha).hearts());
        assertEquals(10, game.state(beta).hearts());
    }

    @Test
    void cacheIsReusedUntilAStateIsCommitted() {
        PlayerIdentity alex = game.join("Alex");
        List<PlayerState> first = await(game.leaderboard.top());
        assertSame(first, await(game.leaderboard.top()));
        game.setHearts(alex, 3);
        List<PlayerState> second = await(game.leaderboard.top());
        assertNotSame(first, second);
        assertEquals(3, second.getFirst().hearts());
    }

    @Test
    void listIsLimited() {
        for (int index = 0; index < LeaderboardService.SIZE + 5; index++) {
            game.join("Player" + index);
        }
        assertEquals(LeaderboardService.SIZE, names().size());
    }
}
