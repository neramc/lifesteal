package dev.lifesteal.domain;

import java.time.Duration;
import java.util.Objects;

/** 게임 균형 설정의 불변 스냅샷. 하나의 요청은 처음부터 끝까지 같은 스냅샷을 사용한다. */
public record GameRules(
        HeartLimits hearts,
        int pvpTransfer,
        int environmentalLoss,
        OverflowPolicy overflowPolicy,
        Duration pairCooldown,
        boolean eliminationEnabled,
        boolean revivalEnabled,
        int revivalHearts,
        boolean heartItemEnabled,
        int minimumHeartsAfterWithdrawal,
        boolean reviveBeaconEnabled) {

    public GameRules {
        Objects.requireNonNull(hearts, "hearts");
        Objects.requireNonNull(overflowPolicy, "overflowPolicy");
        Objects.requireNonNull(pairCooldown, "pairCooldown");
        if (pvpTransfer < 0 || environmentalLoss < 0) {
            throw new IllegalArgumentException("하트 이동량은 0 이상이어야 합니다.");
        }
        if (pairCooldown.isNegative()) {
            throw new IllegalArgumentException("pairCooldown은 0 이상이어야 합니다.");
        }
        if (revivalHearts < 1 || revivalHearts > hearts.maximum()) {
            throw new IllegalArgumentException("revivalHearts는 1 이상, 최대 하트 이하여야 합니다: " + revivalHearts);
        }
        if (minimumHeartsAfterWithdrawal < 1) {
            throw new IllegalArgumentException("인출 후에는 하트가 1개 이상 남아야 합니다.");
        }
    }

    /** 하트가 내려갈 수 있는 최저값. 탈락을 끄면 최소 1개는 남는다. */
    public int floor() {
        return eliminationEnabled ? hearts.minimum() : Math.max(1, hearts.minimum());
    }

    /** 최대 하트를 넘은 분량을 아이템으로 남기는지 여부. */
    public boolean overflowBecomesItem() {
        return heartItemEnabled && overflowPolicy == OverflowPolicy.DROP_HEART_ITEM;
    }
}
