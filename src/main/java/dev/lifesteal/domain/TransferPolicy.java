package dev.lifesteal.domain;

/** 사망으로 이동하거나 사라지는 하트 수를 계산하는 순수 규칙. */
public final class TransferPolicy {

    private TransferPolicy() {}

    /**
     * PvP 사망의 하트 이동량. {@code victimLoss == killerGain + overflow}가 항상 성립한다.
     */
    public record Transfer(int victimLoss, int killerGain, int overflow) {}

    public static Transfer resolveKill(int victimHearts, int killerHearts, boolean killerEliminated, GameRules rules) {
        int loss = lossFrom(victimHearts, rules.pvpTransfer(), rules);
        int room = killerEliminated ? 0 : Math.max(0, rules.hearts().maximum() - killerHearts);
        int gain = Math.min(loss, room);
        return new Transfer(loss, gain, loss - gain);
    }

    public static int environmentalLoss(int hearts, GameRules rules) {
        return lossFrom(hearts, rules.environmentalLoss(), rules);
    }

    private static int lossFrom(int hearts, int amount, GameRules rules) {
        return Math.clamp(hearts - rules.floor(), 0, amount);
    }
}
