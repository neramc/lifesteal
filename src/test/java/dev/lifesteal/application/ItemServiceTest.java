package dev.lifesteal.application;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import dev.lifesteal.application.HeartService.Redemption;
import dev.lifesteal.application.HeartService.Withdrawal;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.support.TestGame;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("sqlite")
class ItemServiceTest {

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

    private List<ItemToken> deliveries() {
        return assertInstanceOf(ItemService.Claim.Available.class, await(game.items.findDeliveries(alex.id())))
                .tokens();
    }

    private List<ItemToken> withdraw(int amount) {
        return assertInstanceOf(
                        Withdrawal.Completed.class, await(game.hearts.withdraw(UUID.randomUUID(), alex.id(), amount)))
                .tokens();
    }

    @Test
    void interruptedDeliveryIsRecoveredAfterRestart() {
        List<ItemToken> tokens = withdraw(3);
        game.restart();
        assertEquals(Set.copyOf(tokens), Set.copyOf(deliveries()));
        assertEquals(3, deliveries().size());
        assertEquals(10, game.totalHearts());
    }

    @Test
    void onlyUndeliveredItemsRemainWhenInventoryWasPartiallyFull() {
        withdraw(3);
        List<ItemToken> pending = deliveries();
        await(game.items.confirmDelivered(
                List.of(pending.get(0).id(), pending.get(1).id())));
        assertEquals(List.of(pending.get(2)), deliveries());
    }

    @Test
    void confirmingTwiceIsHarmless() {
        UUID token = withdraw(1).getFirst().id();
        await(game.items.confirmDelivered(List.of(token)));
        await(game.items.confirmDelivered(List.of(token)));
        assertEquals(List.of(), deliveries());
    }

    @Test
    void redeemedItemIsNeverDeliveredAgain() {
        ItemToken token = withdraw(1).getFirst();
        assertInstanceOf(
                Redemption.Completed.class, await(game.hearts.redeem(UUID.randomUUID(), alex.id(), token.id())));
        assertEquals(List.of(), deliveries());
    }

    @Test
    void craftedTokenRegisteredBeforeUseCanBeRedeemedOnce() {
        game.setHearts(alex, 5);
        ItemToken token = ItemToken.create(TokenType.HEART);
        var registration = game.items.registerCrafted(UUID.randomUUID(), token);
        var redemption = game.hearts.redeem(UUID.randomUUID(), alex.id(), token.id());
        await(registration);
        assertInstanceOf(Redemption.Completed.class, await(redemption));
        assertEquals(6, game.state(alex).hearts());
    }

    @Test
    void grantedItemWaitsForOfflineRecipient() {
        ItemToken token = await(game.items.grant(UUID.randomUUID(), TokenType.REVIVE_BEACON, alex.id()));
        game.restart();
        assertEquals(List.of(token), deliveries());
    }
}
