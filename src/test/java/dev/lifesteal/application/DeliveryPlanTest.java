package dev.lifesteal.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class DeliveryPlanTest {

    private final PlayerSession session = new SessionRegistry().open(new PlayerIdentity(UUID.randomUUID(), "Alice"));
    private final List<ItemToken> tokens =
            Stream.generate(() -> ItemToken.create(TokenType.HEART)).limit(3).toList();

    private DeliveryPlan plan(Set<UUID> carried, int freeSlots) {
        return DeliveryPlan.of(tokens, carried, freeSlots, session::beginDelivery);
    }

    private static List<UUID> ids(List<ItemToken> tokens) {
        return tokens.stream().map(ItemToken::id).toList();
    }

    @Test
    void everythingIsDeliveredWhenThereIsRoom() {
        assertEquals(new DeliveryPlan(tokens, ids(tokens), 0), plan(Set.of(), 36));
    }

    @Test
    void whatDoesNotFitStaysPendingAndCanBeClaimedLater() {
        DeliveryPlan first = plan(Set.of(), 1);

        assertEquals(tokens.subList(0, 1), first.create());
        assertEquals(ids(tokens.subList(0, 1)), first.settled());
        assertEquals(2, first.remaining());

        DeliveryPlan second = plan(Set.copyOf(first.settled()), 5);

        assertEquals(tokens.subList(1, 3), second.create());
        assertEquals(0, second.remaining());
    }

    @Test
    void fullInventoryDeliversNothingAndLosesNothing() {
        assertEquals(new DeliveryPlan(List.of(), List.of(), 3), plan(Set.of(), 0));
        assertEquals(tokens, plan(Set.of(), 3).create());
    }

    @Test
    void itemAlreadyCarriedIsConfirmedWithoutASecondCopyEvenWhenFull() {
        UUID carried = tokens.get(2).id();

        assertEquals(new DeliveryPlan(List.of(), List.of(carried), 2), plan(Set.of(carried), 0));
    }

    @Test
    void repeatedClaimInTheSameSessionDoesNotCreateASecondItem() {
        plan(Set.of(), 36);

        // 받은 아이템을 상자에 옮긴 뒤, 배송 완료가 커밋되기 전에 다시 수령한 경우다.
        DeliveryPlan repeated = plan(Set.of(), 36);

        assertEquals(List.of(), repeated.create());
        assertEquals(ids(tokens), repeated.settled());
        assertFalse(session.beginDelivery(tokens.getFirst().id()));
    }
}
