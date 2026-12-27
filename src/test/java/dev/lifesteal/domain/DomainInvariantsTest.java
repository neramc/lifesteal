package dev.lifesteal.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.support.RulesBuilder;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DomainInvariantsTest {

    private static final UUID FIRST = new UUID(0, 1);
    private static final UUID SECOND = new UUID(-1, 1);

    @ParameterizedTest
    @CsvSource({"10, -1, 20", "0, 0, 20", "21, 0, 20", "2, 3, 20", "10, 0, 0", "10, 0, 513"})
    void invalidLimitsAreRejected(int starting, int minimum, int maximum) {
        assertThrows(IllegalArgumentException.class, () -> new HeartLimits(starting, minimum, maximum));
    }

    @Test
    void revivalHeartsMustFitWithinMaximum() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new RulesBuilder().revivalHearts(21).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> new RulesBuilder().revivalHearts(0).build());
    }

    @Test
    void zeroHeartsMeansEliminationOnlyWhenEnabled() {
        PlayerState state = PlayerState.fresh(FIRST, "Alex", 1).withHearts(0);
        PlayerState settled = EliminationPolicy.settle(state, RulesBuilder.defaults());
        assertTrue(settled.eliminated());
        assertEquals(1, settled.statistics().eliminations());
        assertSame(settled, EliminationPolicy.settle(settled, RulesBuilder.defaults()));

        GameRules disabled = new RulesBuilder().eliminationEnabled(false).build();
        assertFalse(EliminationPolicy.settle(state, disabled).eliminated());
    }

    @Test
    void remainingHeartPreventsElimination() {
        PlayerState state = PlayerState.fresh(FIRST, "Alex", 1);
        assertSame(state, EliminationPolicy.settle(state, RulesBuilder.defaults()));
    }

    @Test
    void eliminationCancelsUnappliedRevival() {
        PlayerState revived = PlayerState.fresh(FIRST, "Alex", 1).eliminate().revive(5);
        assertTrue(revived.revivalPending());
        assertFalse(revived.eliminate().revivalPending());
    }

    @Test
    void impossibleStatesAreRejected() {
        PlayerState eliminated = PlayerState.fresh(FIRST, "Alex", 1).eliminate();
        assertThrows(IllegalArgumentException.class, () -> eliminated.withHearts(1));
        assertThrows(IllegalArgumentException.class, () -> PlayerState.fresh(FIRST, "Alex", -1));
    }

    @Test
    void pairIgnoresDirection() {
        assertEquals(PlayerPair.of(FIRST, SECOND), PlayerPair.of(SECOND, FIRST));
        assertThrows(IllegalArgumentException.class, () -> PlayerPair.of(FIRST, FIRST));
    }
}
