package dev.lifesteal.domain;

/** 하트를 모두 잃은 플레이어를 탈락시킬지 결정하는 순수 규칙. */
public final class EliminationPolicy {

    private EliminationPolicy() {}

    /** 하트가 0이면 탈락 상태로 바꾼다. 이미 탈락했거나 탈락 기능이 꺼져 있으면 그대로 둔다. */
    public static PlayerState settle(PlayerState state, GameRules rules) {
        boolean eliminated = rules.eliminationEnabled() && !state.eliminated() && state.hearts() == 0;
        return eliminated ? state.eliminate() : state;
    }
}
