package dev.lifesteal.domain;

import java.time.Duration;

/**
 * 전투 판정 설정.
 *
 * @param tagDuration 마지막 PvP 피해 이후 전투 상태가 유지되는 시간
 * @param killCreditWindow 환경 피해로 죽어도 마지막 공격자의 처치로 인정하는 시간
 */
public record CombatRules(boolean enabled, Duration tagDuration, boolean logoutPenalty, Duration killCreditWindow) {

    public CombatRules {
        if (tagDuration.isNegative() || killCreditWindow.isNegative()) {
            throw new IllegalArgumentException("전투 시간은 0 이상이어야 합니다.");
        }
    }
}
