package dev.lifesteal.application;

import java.util.Objects;
import java.util.UUID;

/**
 * 이벤트 스레드에서 복사한 사망 정보.
 *
 * @param operationId 사망 하나를 식별한다. 같은 값으로 다시 제출하면 무시된다.
 * @param killer 유효한 PvP 처치가 아니면 {@code null}
 * @param cause 탈락 기록에 남길 피해 원인
 */
public record DeathReport(UUID operationId, PlayerIdentity victim, PlayerIdentity killer, String cause) {

    public DeathReport {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(victim, "victim");
        Objects.requireNonNull(cause, "cause");
        if (killer != null && killer.id().equals(victim.id())) {
            throw new IllegalArgumentException("자기 자신은 킬러가 될 수 없습니다: " + victim.id());
        }
    }
}
