package dev.lifesteal.application;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.application.RevivalService.Revival;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.persistence.TokenRepository.Status;
import dev.lifesteal.support.RulesBuilder;
import dev.lifesteal.support.TestGame;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("sqlite")
class RevivalServiceTest {

    @TempDir
    Path directory;

    private TestGame game;
    private PlayerIdentity alex;
    private PlayerIdentity steve;

    @BeforeEach
    void open() {
        game = new TestGame(directory);
        alex = game.join("Alex", 1);
        steve = game.join("Steve");
        game.die(alex);
        assertTrue(game.state(alex).eliminated());
    }

    @AfterEach
    void close() {
        game.close();
    }

    private ItemToken beacon() {
        return await(game.items.grant(UUID.randomUUID(), TokenType.REVIVE_BEACON, steve.id()));
    }

    private Revival revive(PlayerIdentity actor, String target, ItemToken beacon) {
        return await(game.revivals.reviveWithBeacon(UUID.randomUUID(), actor.id(), target, beacon.id()));
    }

    @Test
    void beaconRevivesOfflinePlayerAndStateSurvivesRestartUntilApplied() {
        var revived = assertInstanceOf(Revival.Completed.class, revive(steve, "alex", beacon()));
        assertEquals(5, revived.target().hearts());
        assertEquals(1, revived.target().statistics().revivals());

        game.restart();
        PlayerState joined = await(game.hearts.join(alex));
        assertTrue(joined.revivalPending());
        assertFalse(joined.eliminated());

        await(game.revivals.confirmApplied(alex.id()));
        assertFalse(game.state(alex).revivalPending());
        assertEquals(1, game.queryLong("SELECT COUNT(*) FROM revivals WHERE applied_at IS NOT NULL"));
        long version = game.state(alex).version();
        await(game.revivals.confirmApplied(alex.id()));
        assertEquals(version, game.state(alex).version());
    }

    @Test
    void beaconIsConsumedOnlyBySuccessfulRevival() {
        ItemToken beacon = beacon();
        assertInstanceOf(Revival.UnknownTarget.class, revive(steve, "Nobody", beacon));
        assertInstanceOf(Revival.NotEliminated.class, revive(steve, "Steve", beacon));
        assertInstanceOf(Revival.Completed.class, revive(steve, "Alex", beacon));
        assertInstanceOf(Revival.NotEliminated.class, revive(steve, "Alex", beacon()));
        assertEquals(new Revival.InvalidToken(Status.REDEEMED), revive(steve, "Alex", beacon));
    }

    @Test
    void oneBeaconCannotReviveTwoPlayersConcurrently() {
        List<PlayerIdentity> targets = IntStream.range(0, 10)
                .mapToObj(index -> game.join("Target" + index, 1))
                .toList();
        targets.forEach(game::die);
        ItemToken beacon = beacon();

        List<CompletableFuture<Revival>> attempts = targets.parallelStream()
                .map(target ->
                        game.revivals.reviveWithBeacon(UUID.randomUUID(), steve.id(), target.name(), beacon.id()))
                .toList();
        assertEquals(
                1,
                attempts.stream()
                        .map(TestGame::await)
                        .filter(Revival.Completed.class::isInstance)
                        .count());
        assertEquals(1, game.queryLong("SELECT COUNT(*) FROM revivals"));
    }

    @Test
    void eliminatedPlayerCannotReviveThemselves() {
        assertInstanceOf(Revival.ActorEliminated.class, revive(alex, "Alex", beacon()));
        assertTrue(game.state(alex).eliminated());
    }

    @Test
    void heartItemCannotBeUsedAsBeacon() {
        ItemToken heart = await(game.items.grant(UUID.randomUUID(), TokenType.HEART, steve.id()));
        assertEquals(new Revival.InvalidToken(Status.UNKNOWN), revive(steve, "Alex", heart));
    }

    @Test
    void administratorCanReviveFromConsoleEvenWhenBeaconsAreDisabled() {
        ItemToken beacon = beacon();
        game.rules = new RulesBuilder().revivalEnabled(false).revivalHearts(3).build();
        assertInstanceOf(Revival.Disabled.class, revive(steve, "Alex", beacon));
        var revived = assertInstanceOf(
                Revival.Completed.class, await(game.revivals.reviveAsAdministrator(UUID.randomUUID(), null, "Alex")));
        assertEquals(3, revived.target().hearts());
        assertEquals(1, game.queryLong("SELECT COUNT(*) FROM revivals WHERE actor_uuid IS NULL AND token_id IS NULL"));
    }

    @Test
    void dyingAgainBeforeRevivalWasAppliedEliminatesAgain() {
        revive(steve, "Alex", beacon());
        game.setHearts(alex, 1);
        game.die(alex);
        PlayerState state = game.state(alex);
        assertTrue(state.eliminated());
        assertFalse(state.revivalPending());
        await(game.revivals.confirmApplied(alex.id()));
        assertTrue(game.state(alex).eliminated());
    }

    @Test
    void eliminatedPlayersAreListed() {
        assertEquals(
                List.of("Alex"),
                await(game.revivals.eliminatedPlayers()).stream()
                        .map(PlayerState::name)
                        .toList());
    }
}
