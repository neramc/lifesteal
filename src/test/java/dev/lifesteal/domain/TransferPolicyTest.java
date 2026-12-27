package dev.lifesteal.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.lifesteal.domain.TransferPolicy.Transfer;
import dev.lifesteal.support.RulesBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TransferPolicyTest {

    @ParameterizedTest(name = "피해자 {0}, 킬러 {1}, 이동량 {2} → 손실 {3}, 획득 {4}, 초과 {5}")
    @CsvSource({
        "10, 10, 1, 1, 1, 0",
        "1, 10, 1, 1, 1, 0",
        "10, 19, 1, 1, 1, 0",
        "10, 20, 1, 1, 0, 1",
        "2, 10, 5, 2, 2, 0",
        "10, 18, 5, 5, 2, 3",
        "0, 10, 1, 0, 0, 0",
        "10, 10, 0, 0, 0, 0",
        "10, 25, 1, 1, 0, 1",
    })
    void killMovesHeartsWithinLimits(int victim, int killer, int amount, int loss, int gain, int overflow) {
        GameRules rules = new RulesBuilder().pvpTransfer(amount).build();
        assertEquals(new Transfer(loss, gain, overflow), TransferPolicy.resolveKill(victim, killer, false, rules));
    }

    @Test
    void killNeverCreatesOrDestroysHearts() {
        for (int amount = 0; amount <= 6; amount++) {
            GameRules rules = new RulesBuilder().pvpTransfer(amount).build();
            for (int victim = 0; victim <= 20; victim++) {
                for (int killer = 0; killer <= 20; killer++) {
                    for (boolean killerEliminated : new boolean[] {false, true}) {
                        Transfer transfer = TransferPolicy.resolveKill(victim, killer, killerEliminated, rules);
                        assertEquals(transfer.victimLoss(), transfer.killerGain() + transfer.overflow());
                    }
                }
            }
        }
    }

    @Test
    void eliminatedKillerReceivesNothing() {
        assertEquals(new Transfer(1, 0, 1), TransferPolicy.resolveKill(10, 0, true, RulesBuilder.defaults()));
    }

    @Test
    void lossStopsAtConfiguredMinimum() {
        GameRules rules = new RulesBuilder().hearts(10, 3, 20).pvpTransfer(5).build();
        assertEquals(new Transfer(1, 1, 0), TransferPolicy.resolveKill(4, 10, false, rules));
        assertEquals(new Transfer(0, 0, 0), TransferPolicy.resolveKill(3, 10, false, rules));
        assertEquals(0, TransferPolicy.environmentalLoss(2, rules));
    }

    @Test
    void lastHeartIsKeptWhenEliminationIsDisabled() {
        GameRules rules = new RulesBuilder().eliminationEnabled(false).build();
        assertEquals(new Transfer(0, 0, 0), TransferPolicy.resolveKill(1, 10, false, rules));
        assertEquals(0, TransferPolicy.environmentalLoss(1, rules));
    }

    @Test
    void environmentalLossFollowsConfiguration() {
        assertEquals(1, TransferPolicy.environmentalLoss(10, RulesBuilder.defaults()));
        assertEquals(1, TransferPolicy.environmentalLoss(1, RulesBuilder.defaults()));
        assertEquals(
                0,
                TransferPolicy.environmentalLoss(
                        10, new RulesBuilder().environmentalLoss(0).build()));
    }
}
