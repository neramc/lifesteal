package dev.lifesteal.application;

import dev.lifesteal.domain.EliminationPolicy;
import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.HeartChange;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.persistence.UnitOfWork;
import java.sql.SQLException;
import java.util.UUID;

/** 하트 변경, 원장 기록, 탈락 판정을 항상 함께 수행하는 단일 경로. */
final class HeartLedger {

    private HeartLedger() {}

    /**
     * 변경 맥락.
     *
     * @param counterpartId 상대 플레이어. 없으면 {@code null}
     * @param cause 탈락 기록에 남길 원인
     */
    record Entry(UUID operationId, HeartChange reason, UUID counterpartId, String cause) {}

    /** {@code after}의 하트가 0이면 탈락까지 처리한 최종 상태를 저장하고 반환한다. */
    static PlayerState apply(UnitOfWork work, PlayerState before, PlayerState after, Entry entry, GameRules rules)
            throws SQLException {
        PlayerState settled = EliminationPolicy.settle(after, rules);
        PlayerState saved = work.save(settled);
        int delta = saved.hearts() - before.hearts();
        if (delta != 0) {
            work.history()
                    .recordHeartChange(
                            entry.operationId(),
                            saved.id(),
                            entry.counterpartId(),
                            entry.reason(),
                            delta,
                            saved.hearts());
        }
        if (saved.eliminated() && !before.eliminated()) {
            work.history().recordElimination(entry.operationId(), saved.id(), entry.counterpartId(), entry.cause());
        }
        return saved;
    }
}
