package dev.lifesteal.application;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.application.TransferService.Settlement;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.OverflowPolicy;
import dev.lifesteal.domain.PlayerStatistics;
import dev.lifesteal.support.RulesBuilder;
import dev.lifesteal.support.TestGame;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("sqlite")
class TransferServiceTest {

    @TempDir
    Path directory;

    private TestGame game;
    private PlayerIdentity alex;
    private PlayerIdentity steve;

    @BeforeEach
    void open() {
        game = new TestGame(directory);
        alex = game.join("Alex");
        steve = game.join("Steve");
    }

    @AfterEach
    void close() {
        game.close();
    }

    @Test
    void killMovesOneHeartAndUpdatesStatistics() {
        var kill = assertInstanceOf(Settlement.PlayerKill.class, game.kill(alex, steve));

        assertEquals(9, kill.victim().hearts());
        assertEquals(11, kill.killer().hearts());
        assertEquals(kill.victim(), game.state(alex));
        assertEquals(kill.killer(), game.state(steve));
        assertEquals(new PlayerStatistics(0, 1, 0, 1, 0, 0, 0), game.state(alex).statistics());
        assertEquals(
                new PlayerStatistics(1, 0, 1, 0, 0, 0, 0), game.state(steve).statistics());
        assertEquals(20, game.totalHearts());
    }

    @Test
    void sameDeathIsSettledOnce() {
        DeathReport report = new DeathReport(UUID.randomUUID(), alex, steve, "PLAYER_ATTACK");
        assertInstanceOf(Settlement.PlayerKill.class, await(game.transfers.settle(report)));
        assertInstanceOf(Settlement.Ignored.class, await(game.transfers.settle(report)));
        assertEquals(9, game.state(alex).hearts());
        assertEquals(1, game.state(alex).statistics().deaths());
    }

    @Test
    void cooldownBlocksBothDirectionsAndSurvivesRestart() {
        game.kill(alex, steve);
        game.clock.advance(Duration.ofSeconds(599));
        game.restart();

        var blocked = assertInstanceOf(Settlement.OnCooldown.class, game.kill(steve, alex));
        assertEquals(Duration.ofSeconds(1), blocked.remaining());
        assertInstanceOf(Settlement.OnCooldown.class, game.kill(alex, steve));
        assertEquals(9, game.state(alex).hearts());
        assertEquals(11, game.state(steve).hearts());
        assertEquals(1, game.state(steve).statistics().kills());

        game.clock.advance(Duration.ofSeconds(1));
        assertInstanceOf(Settlement.PlayerKill.class, game.kill(steve, alex));
        assertEquals(10, game.state(alex).hearts());
    }

    @Test
    void cooldownDoesNotAffectOtherPairs() {
        PlayerIdentity sunny = game.join("Sunny");
        game.kill(alex, steve);
        assertInstanceOf(Settlement.PlayerKill.class, game.kill(alex, sunny));
        assertEquals(8, game.state(alex).hearts());
    }

    @Test
    void cooldownDoesNotGrowWhenClockMovesBackwards() {
        game.kill(alex, steve);
        game.clock.advance(Duration.ofHours(-5));
        var blocked = assertInstanceOf(Settlement.OnCooldown.class, game.kill(alex, steve));
        assertEquals(Duration.ofSeconds(600), blocked.remaining());
    }

    @Test
    void disabledCooldownAllowsRepeatedKills() {
        game.rules = new RulesBuilder().pairCooldown(Duration.ZERO).build();
        game.kill(alex, steve);
        assertInstanceOf(Settlement.PlayerKill.class, game.kill(alex, steve));
        assertEquals(8, game.state(alex).hearts());
    }

    @Test
    void killerAtMaximumProducesHeartItemInsteadOfExtraHeart() {
        game.setHearts(steve, 20);
        var kill = assertInstanceOf(Settlement.PlayerKill.class, game.kill(alex, steve));

        assertEquals(20, kill.killer().hearts());
        assertEquals(9, kill.victim().hearts());
        assertEquals(1, kill.overflow().size());
        assertEquals(30, game.totalHearts());
        var claim = assertInstanceOf(ItemService.Claim.Available.class, await(game.items.findDeliveries(steve.id())));
        assertEquals(kill.overflow(), claim.tokens());
    }

    @Test
    void discardPolicyDestroysOverflow() {
        game.rules = new RulesBuilder().overflowPolicy(OverflowPolicy.DISCARD).build();
        game.setHearts(steve, 20);
        var kill = assertInstanceOf(Settlement.PlayerKill.class, game.kill(alex, steve));
        assertEquals(List.<ItemToken>of(), kill.overflow());
        assertEquals(29, game.totalHearts());
    }

    @Test
    void lastHeartEliminatesVictimAndRecordsHistory() {
        game.setHearts(alex, 1);
        var kill = assertInstanceOf(Settlement.PlayerKill.class, game.kill(alex, steve));

        assertTrue(kill.victim().eliminated());
        assertEquals(0, kill.victim().hearts());
        assertEquals(1, kill.victim().statistics().eliminations());
        assertEquals(
                1,
                game.queryLong("SELECT COUNT(*) FROM eliminations WHERE cause = 'PLAYER_ATTACK' AND killer_uuid = '"
                        + steve.id() + "'"));
        game.restart();
        assertTrue(await(game.hearts.join(alex)).eliminated());
        assertInstanceOf(Settlement.Ignored.class, game.die(alex));
        assertInstanceOf(Settlement.Ignored.class, game.kill(alex, steve));
    }

    @Test
    void mutualKillNeverGivesHeartsToEliminatedPlayer() {
        game.rules = new RulesBuilder().pairCooldown(Duration.ZERO).build();
        game.setHearts(alex, 1);
        game.kill(alex, steve);
        var second = assertInstanceOf(Settlement.PlayerKill.class, game.kill(steve, alex));

        assertTrue(second.killer().eliminated());
        assertEquals(0, second.killer().hearts());
        assertEquals(1, second.overflow().size());
        assertEquals(11, game.totalHearts());
    }

    @Test
    void environmentalDeathLosesHeartWithoutReward() {
        var death = assertInstanceOf(Settlement.Environmental.class, game.die(alex));
        assertEquals(1, death.lost());
        assertEquals(9, game.state(alex).hearts());
        assertEquals(10, game.state(steve).hearts());
        assertEquals(0, game.queryLong("SELECT COUNT(*) FROM pair_cooldowns"));
    }

    @Test
    void environmentalLossCanBeDisabled() {
        game.rules = new RulesBuilder().environmentalLoss(0).build();
        var death = assertInstanceOf(Settlement.Environmental.class, game.die(alex));
        assertEquals(0, death.lost());
        assertEquals(10, game.state(alex).hearts());
        assertEquals(1, game.state(alex).statistics().deaths());
    }

    @Test
    void deathWithoutMovedHeartDoesNotStartCooldown() {
        game.rules = new RulesBuilder().hearts(10, 10, 20).build();
        assertInstanceOf(Settlement.PlayerKill.class, game.kill(alex, steve));
        assertEquals(0, game.queryLong("SELECT COUNT(*) FROM pair_cooldowns"));
        assertEquals(10, game.state(steve).hearts());
    }

    @Test
    void playerWhoseJoinWasNotStoredIsRegisteredByTheDeath() {
        PlayerIdentity stranger = new PlayerIdentity(UUID.randomUUID(), "Stranger");
        assertInstanceOf(Settlement.PlayerKill.class, game.kill(stranger, steve));
        assertEquals(9, game.state(stranger).hearts());
    }

    @Test
    void concurrentKillsOfTheSamePairTransferOnce() throws Exception {
        List<CompletableFuture<Settlement>> results = runConcurrently(
                64,
                index -> game.transfers.settle(new DeathReport(
                        UUID.randomUUID(), index % 2 == 0 ? alex : steve, index % 2 == 0 ? steve : alex, "TEST")));

        long transfers = results.stream()
                .map(TestGame::await)
                .filter(Settlement.PlayerKill.class::isInstance)
                .count();
        assertEquals(1, transfers);
        assertEquals(20, game.totalHearts());
    }

    @Test
    void concurrentMixedOperationsConserveHearts() throws Exception {
        game.rules = new RulesBuilder().pairCooldown(Duration.ZERO).build();
        PlayerIdentity sunny = game.join("Sunny");
        List<PlayerIdentity> players = List.of(alex, steve, sunny);
        long before = game.totalHearts();

        List<CompletableFuture<Object>> results = runConcurrently(300, index -> {
            PlayerIdentity player = players.get(index % 3);
            PlayerIdentity other = players.get((index + 1) % 3);
            if (index % 5 == 0) {
                return game.hearts.withdraw(UUID.randomUUID(), player.id(), 1).thenApply(Object.class::cast);
            }
            return game.transfers
                    .settle(new DeathReport(UUID.randomUUID(), player, other, "TEST"))
                    .thenApply(Object.class::cast);
        });
        results.forEach(TestGame::await);

        assertEquals(before, game.totalHearts());
        for (PlayerIdentity player : players) {
            assertFalse(game.state(player).hearts() > 20);
        }
    }

    private interface Action<T> {
        CompletableFuture<T> run(int index);
    }

    private static <T> List<CompletableFuture<T>> runConcurrently(int count, Action<T> action) throws Exception {
        try (ExecutorService regions = Executors.newFixedThreadPool(8)) {
            List<java.util.concurrent.Future<CompletableFuture<T>>> submitted = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                int current = index;
                submitted.add(regions.submit(() -> action.run(current)));
            }
            List<CompletableFuture<T>> results = new ArrayList<>();
            for (var future : submitted) {
                results.add(future.get());
            }
            return results;
        }
    }
}
