package dev.lifesteal.support;

import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.HeartLimits;
import dev.lifesteal.domain.OverflowPolicy;
import java.time.Duration;

/** 기본 게임 규칙에서 필요한 값만 바꾼다. */
public final class RulesBuilder {

    private HeartLimits hearts = new HeartLimits(10, 0, 20);
    private int pvpTransfer = 1;
    private int environmentalLoss = 1;
    private OverflowPolicy overflowPolicy = OverflowPolicy.DROP_HEART_ITEM;
    private Duration pairCooldown = Duration.ofSeconds(600);
    private boolean eliminationEnabled = true;
    private boolean revivalEnabled = true;
    private int revivalHearts = 5;
    private boolean heartItemEnabled = true;

    public static GameRules defaults() {
        return new RulesBuilder().build();
    }

    public RulesBuilder hearts(int starting, int minimum, int maximum) {
        this.hearts = new HeartLimits(starting, minimum, maximum);
        return this;
    }

    public RulesBuilder pvpTransfer(int value) {
        this.pvpTransfer = value;
        return this;
    }

    public RulesBuilder environmentalLoss(int value) {
        this.environmentalLoss = value;
        return this;
    }

    public RulesBuilder overflowPolicy(OverflowPolicy value) {
        this.overflowPolicy = value;
        return this;
    }

    public RulesBuilder pairCooldown(Duration value) {
        this.pairCooldown = value;
        return this;
    }

    public RulesBuilder eliminationEnabled(boolean value) {
        this.eliminationEnabled = value;
        return this;
    }

    public RulesBuilder revivalEnabled(boolean value) {
        this.revivalEnabled = value;
        return this;
    }

    public RulesBuilder revivalHearts(int value) {
        this.revivalHearts = value;
        return this;
    }

    public RulesBuilder heartItemEnabled(boolean value) {
        this.heartItemEnabled = value;
        return this;
    }

    public GameRules build() {
        return new GameRules(
                hearts,
                pvpTransfer,
                environmentalLoss,
                overflowPolicy,
                pairCooldown,
                eliminationEnabled,
                revivalEnabled,
                revivalHearts,
                heartItemEnabled,
                1,
                true);
    }
}
