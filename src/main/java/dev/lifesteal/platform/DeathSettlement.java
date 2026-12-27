package dev.lifesteal.platform;

import dev.lifesteal.application.CombatService;
import dev.lifesteal.application.DeathReport;
import dev.lifesteal.application.PlayerIdentity;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.SessionRegistry;
import dev.lifesteal.application.TransferService;
import dev.lifesteal.application.TransferService.Settlement;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.messaging.Durations;
import dev.lifesteal.messaging.Message;
import java.util.UUID;

/** 사망 하나를 정산하고 결과를 당사자와 서버에 알린다. */
final class DeathSettlement {

    private final SessionRegistry sessions;
    private final CombatService combat;
    private final TransferService transfers;
    private final ItemDelivery delivery;
    private final Scheduling scheduling;
    private final Completions completions;
    private final Feedback feedback;

    DeathSettlement(
            SessionRegistry sessions,
            CombatService combat,
            TransferService transfers,
            ItemDelivery delivery,
            Scheduling scheduling,
            Completions completions,
            Feedback feedback) {
        this.sessions = sessions;
        this.combat = combat;
        this.transfers = transfers;
        this.delivery = delivery;
        this.scheduling = scheduling;
        this.completions = completions;
        this.feedback = feedback;
    }

    /**
     * 이번 생명의 사망을 한 번만 정산한다. 전투 중 접속 종료와 사망 이벤트가 이어서 발생해도 먼저 온 것만 처리한다.
     *
     * @param killer 플레이어에게 죽은 것이 아니면 {@code null}
     * @return 이 호출이 사망을 처리했는지 여부
     */
    boolean settle(PlayerSession victim, PlayerIdentity killer, String cause, WorldPoint place) {
        if (!victim.beginDeath()) {
            return false;
        }
        combat.clear(victim);
        if (killer != null) {
            sessions.find(killer.id()).ifPresent(winner -> combat.release(winner, victim.player()));
        }
        DeathReport report = new DeathReport(UUID.randomUUID(), victim.player(), killer, cause);
        completions.handle(
                transfers.settle(report),
                "사망 정산 operation=" + report.operationId() + " victim="
                        + report.victim().id(),
                settlement -> announce(report, settlement, place),
                () -> feedback.send(report.victim().id(), Message.ERROR));
        return true;
    }

    private void announce(DeathReport report, Settlement settlement, WorldPoint place) {
        switch (settlement) {
            case Settlement.Ignored() -> {}
            case Settlement.OnCooldown(var remaining) -> {
                String time = Durations.format(remaining);
                feedback.send(
                        report.killer().id(),
                        Message.DEATH_COOLDOWN_KILLER,
                        report.victim().name(),
                        time);
                feedback.send(
                        report.victim().id(),
                        Message.DEATH_COOLDOWN_VICTIM,
                        report.killer().name());
            }
            case Settlement.Environmental(var victim, var lost) -> {
                if (lost > 0) {
                    feedback.send(victim.id(), Message.DEATH_ENVIRONMENT, lost, victim.hearts());
                    announceLoss(victim);
                }
            }
            case Settlement.PlayerKill kill -> announceKill(kill, place);
        }
    }

    private void announceKill(Settlement.PlayerKill kill, WorldPoint place) {
        PlayerState victim = kill.victim();
        PlayerState killer = kill.killer();
        int lost = kill.transfer().victimLoss();
        int gained = kill.transfer().killerGain();
        if (lost == 0) {
            feedback.send(killer.id(), Message.DEATH_NOTHING_TO_TAKE, victim.name());
            return;
        }
        feedback.send(victim.id(), Message.DEATH_VICTIM, killer.name(), lost, victim.hearts());
        announceLoss(victim);
        if (gained > 0) {
            feedback.send(killer.id(), Message.DEATH_KILLER, victim.name(), gained, killer.hearts());
            scheduling.onPlayer(killer.id(), player -> {
                feedback.hearts(player, killer);
                feedback.play(player, Feedback.Cue.HEART_GAINED);
            });
        }
        if (!kill.overflow().isEmpty()) {
            int amount = kill.overflow().size();
            delivery.drop(
                    place,
                    killer.id(),
                    kill.overflow(),
                    dropped -> feedback.send(
                            killer.id(),
                            dropped ? Message.DEATH_OVERFLOW_DROPPED : Message.DEATH_OVERFLOW_PENDING,
                            amount));
        } else if (kill.transfer().overflow() > 0) {
            feedback.send(killer.id(), Message.DEATH_OVERFLOW_DISCARDED);
        }
    }

    private void announceLoss(PlayerState victim) {
        if (victim.eliminated()) {
            feedback.announceElimination(victim);
        } else {
            scheduling.onPlayer(victim.id(), player -> {
                feedback.hearts(player, victim);
                feedback.play(player, Feedback.Cue.HEART_LOST);
            });
        }
    }
}
