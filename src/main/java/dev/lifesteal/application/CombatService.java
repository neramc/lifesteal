package dev.lifesteal.application;

import dev.lifesteal.domain.CombatRules;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** 전투 상태를 시각으로만 판정한다. 만료를 위한 작업을 예약하지 않고 DB에도 쓰지 않는다. */
public final class CombatService {

    private final Supplier<CombatRules> rules;
    private final LongSupplier nanoClock;

    /** @param nanoClock 단조 증가 시계. 운영 환경에서는 {@link System#nanoTime()}이다. */
    public CombatService(Supplier<CombatRules> rules, LongSupplier nanoClock) {
        this.rules = rules;
        this.nanoClock = nanoClock;
    }

    /** 이번 피해로 새로 전투 상태가 된 쪽. 이미 전투 중이었다면 {@code false}다. */
    public record Tagged(boolean victim, boolean attacker) {}

    public Tagged recordHit(PlayerSession victim, PlayerSession attacker) {
        boolean victimWasFighting = opponent(victim).isPresent();
        boolean attackerWasFighting = opponent(attacker).isPresent();
        long now = nanoClock.getAsLong();
        victim.received.set(new PlayerSession.Hit(attacker.player(), now));
        attacker.dealt.set(new PlayerSession.Hit(victim.player(), now));
        boolean enabled = rules.get().enabled();
        return new Tagged(enabled && !victimWasFighting, enabled && !attackerWasFighting);
    }

    /** 환경 피해로 죽었을 때 처치로 인정할 마지막 공격자. */
    public Optional<PlayerIdentity> killCredit(PlayerSession victim) {
        return recentOpponent(victim.received.get(), rules.get().killCreditWindow());
    }

    /** 전투 중이면 상대를 반환한다. 자신을 공격한 상대가 우선이다. */
    public Optional<PlayerIdentity> opponent(PlayerSession session) {
        CombatRules current = rules.get();
        if (!current.enabled()) {
            return Optional.empty();
        }
        return recentOpponent(session.received.get(), current.tagDuration())
                .or(() -> recentOpponent(session.dealt.get(), current.tagDuration()));
    }

    /** 접속 종료를 처치로 처리해야 하면 상대를 반환한다. */
    public Optional<PlayerIdentity> logoutOpponent(PlayerSession session) {
        return rules.get().logoutPenalty() ? opponent(session) : Optional.empty();
    }

    /** 상대가 죽어 전투가 끝났다. 다른 플레이어와의 전투 기록은 남긴다. */
    public void release(PlayerSession session, PlayerIdentity defeated) {
        forget(session.received, defeated);
        forget(session.dealt, defeated);
    }

    private static void forget(AtomicReference<PlayerSession.Hit> record, PlayerIdentity opponent) {
        record.updateAndGet(hit -> hit != null && hit.opponent().equals(opponent) ? null : hit);
    }

    public void clear(PlayerSession session) {
        session.received.set(null);
        session.dealt.set(null);
    }

    private Optional<PlayerIdentity> recentOpponent(PlayerSession.Hit hit, Duration window) {
        if (hit == null || nanoClock.getAsLong() - hit.at() >= window.toNanos()) {
            return Optional.empty();
        }
        return Optional.of(hit.opponent());
    }
}
