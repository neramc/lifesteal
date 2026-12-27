package dev.lifesteal.application;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.application.HeartService.Adjustment;
import dev.lifesteal.application.HeartService.AdjustmentKind;
import dev.lifesteal.application.HeartService.Redemption;
import dev.lifesteal.application.HeartService.Withdrawal;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.persistence.TokenRepository.Status;
import dev.lifesteal.support.RulesBuilder;
import dev.lifesteal.support.TestGame;
import java.nio.file.Path;
import java.util.HashSet;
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
class HeartServiceTest {

    @TempDir
    Path directory;

    private TestGame game;
    private PlayerIdentity alex;

    @BeforeEach
    void open() {
        game = new TestGame(directory);
        alex = game.join("Alex");
    }

    @AfterEach
    void close() {
        game.close();
    }

    private Withdrawal withdraw(int amount) {
        return await(game.hearts.withdraw(UUID.randomUUID(), alex.id(), amount));
    }

    private Redemption redeem(PlayerIdentity player, ItemToken token) {
        return await(game.hearts.redeem(UUID.randomUUID(), player.id(), token.id()));
    }

    @Test
    void newPlayerStartsWithConfiguredHeartsAndRejoiningKeepsThem() {
        assertEquals(10, game.state(alex).hearts());
        game.setHearts(alex, 7);
        game.restart();
        assertEquals(7, await(game.hearts.join(alex)).hearts());
    }

    @Test
    void renamedPlayerKeepsHeartsAndIsFoundByNewName() {
        game.setHearts(alex, 7);
        await(game.hearts.join(new PlayerIdentity(alex.id(), "AlexNew")));
        assertEquals(7, await(game.hearts.findByName("alexnew")).orElseThrow().hearts());
        assertTrue(await(game.hearts.findByName("Alex")).isEmpty());
    }

    @Test
    void joiningAfterMaximumWasLoweredClampsHearts() {
        game.setHearts(alex, 20);
        game.rules = new RulesBuilder().hearts(10, 0, 15).build();
        assertEquals(15, await(game.hearts.join(alex)).hearts());
        assertEquals(15, game.state(alex).hearts());
    }

    @Test
    void withdrawalConvertsHeartsIntoTheSameNumberOfUniqueTokens() {
        var completed = assertInstanceOf(Withdrawal.Completed.class, withdraw(3));
        assertEquals(7, completed.state().hearts());
        assertEquals(3, new HashSet<>(completed.tokens()).size());
        assertEquals(3, completed.state().statistics().withdrawals());
        assertEquals(10, game.totalHearts());
    }

    @Test
    void withdrawalKeepsAtLeastOneHeart() {
        assertEquals(new Withdrawal.Insufficient(10, 9), withdraw(10));
        assertInstanceOf(Withdrawal.Completed.class, withdraw(9));
        assertEquals(new Withdrawal.Insufficient(1, 0), withdraw(1));
        assertEquals(1, game.state(alex).hearts());
        assertThrows(IllegalArgumentException.class, () -> withdraw(0));
        assertThrows(IllegalArgumentException.class, () -> withdraw(-1));
    }

    @Test
    void repeatedWithdrawalRequestIsAppliedOnce() {
        UUID operation = UUID.randomUUID();
        assertInstanceOf(Withdrawal.Completed.class, await(game.hearts.withdraw(operation, alex.id(), 2)));
        assertInstanceOf(Withdrawal.Duplicate.class, await(game.hearts.withdraw(operation, alex.id(), 2)));
        assertEquals(8, game.state(alex).hearts());
    }

    @Test
    void redeemedTokenNeverGrantsASecondHeart() {
        ItemToken token = assertInstanceOf(Withdrawal.Completed.class, withdraw(1))
                .tokens()
                .getFirst();
        assertInstanceOf(Redemption.Completed.class, redeem(alex, token));
        assertEquals(new Redemption.InvalidToken(Status.REDEEMED), redeem(alex, token));
        game.restart();
        assertEquals(new Redemption.InvalidToken(Status.REDEEMED), redeem(alex, token));
        assertEquals(10, game.state(alex).hearts());
    }

    @Test
    void concurrentRedemptionsOfOneTokenSucceedOnce() {
        PlayerIdentity steve = game.join("Steve");
        ItemToken token = assertInstanceOf(Withdrawal.Completed.class, withdraw(1))
                .tokens()
                .getFirst();
        List<CompletableFuture<Redemption>> attempts = IntStream.range(0, 40)
                .parallel()
                .mapToObj(index ->
                        game.hearts.redeem(UUID.randomUUID(), index % 2 == 0 ? alex.id() : steve.id(), token.id()))
                .toList();
        assertEquals(
                1,
                attempts.stream()
                        .map(TestGame::await)
                        .filter(Redemption.Completed.class::isInstance)
                        .count());
        assertEquals(20, game.totalHearts());
    }

    @Test
    void anotherPlayerCanRedeemATradedHeart() {
        PlayerIdentity steve = game.join("Steve");
        ItemToken token = assertInstanceOf(Withdrawal.Completed.class, withdraw(1))
                .tokens()
                .getFirst();
        assertInstanceOf(Redemption.Completed.class, redeem(steve, token));
        assertEquals(11, game.state(steve).hearts());
    }

    @Test
    void redemptionAtMaximumKeepsTheTokenUsable() {
        PlayerIdentity steve = game.join("Steve", 20);
        ItemToken token = assertInstanceOf(Withdrawal.Completed.class, withdraw(1))
                .tokens()
                .getFirst();
        assertEquals(new Redemption.AtMaximum(20), redeem(steve, token));
        assertInstanceOf(Redemption.Completed.class, redeem(alex, token));
    }

    @Test
    void forgedAndWrongTypeTokensAreRejected() {
        assertEquals(new Redemption.InvalidToken(Status.UNKNOWN), redeem(alex, ItemToken.create(TokenType.HEART)));
        ItemToken beacon = await(game.items.grant(UUID.randomUUID(), TokenType.REVIVE_BEACON, alex.id()));
        assertEquals(new Redemption.InvalidToken(Status.UNKNOWN), redeem(alex, beacon));
        assertEquals(10, game.state(alex).hearts());
    }

    @Test
    void eliminatedPlayerCannotUseHeartsToReturn() {
        ItemToken token = assertInstanceOf(Withdrawal.Completed.class, withdraw(9))
                .tokens()
                .getFirst();
        game.die(alex);
        assertTrue(game.state(alex).eliminated());
        assertInstanceOf(Redemption.Eliminated.class, redeem(alex, token));
        assertInstanceOf(Withdrawal.Eliminated.class, withdraw(1));
        assertInstanceOf(ItemService.Claim.Eliminated.class, await(game.items.findDeliveries(alex.id())));
        assertInstanceOf(
                Adjustment.Eliminated.class,
                await(game.hearts.adjust(UUID.randomUUID(), alex.id(), AdjustmentKind.GIVE, 5)));
    }

    @Test
    void disabledHeartItemsRejectWithdrawalAndRedemption() {
        ItemToken token = assertInstanceOf(Withdrawal.Completed.class, withdraw(1))
                .tokens()
                .getFirst();
        game.rules = new RulesBuilder().heartItemEnabled(false).build();
        assertInstanceOf(Withdrawal.Disabled.class, withdraw(1));
        assertInstanceOf(Redemption.Disabled.class, redeem(alex, token));
        assertEquals(10, game.totalHearts());
    }

    @Test
    void administratorAdjustmentIsExactOrRejected() {
        var set = assertInstanceOf(
                Adjustment.Completed.class,
                await(game.hearts.adjust(UUID.randomUUID(), alex.id(), AdjustmentKind.SET, 20)));
        assertEquals(20, set.after().hearts());
        for (var invalid : List.of(
                new Object[] {AdjustmentKind.GIVE, 1},
                new Object[] {AdjustmentKind.TAKE, 21},
                new Object[] {AdjustmentKind.SET, -1},
                new Object[] {AdjustmentKind.TAKE, -1},
                new Object[] {AdjustmentKind.GIVE, Integer.MAX_VALUE},
                new Object[] {AdjustmentKind.TAKE, Integer.MAX_VALUE})) {
            assertEquals(
                    new Adjustment.OutOfRange(20, 0, 20),
                    await(game.hearts.adjust(
                            UUID.randomUUID(), alex.id(), (AdjustmentKind) invalid[0], (int) invalid[1])));
        }
        assertEquals(20, game.state(alex).hearts());
    }

    @Test
    void administratorTakingLastHeartEliminates() {
        var taken = assertInstanceOf(
                Adjustment.Completed.class,
                await(game.hearts.adjust(UUID.randomUUID(), alex.id(), AdjustmentKind.TAKE, 10)));
        assertTrue(taken.after().eliminated());
        assertEquals(1, game.queryLong("SELECT COUNT(*) FROM eliminations WHERE cause = 'ADMIN_TAKE'"));
    }
}
