package dev.lifesteal.platform;

import dev.lifesteal.application.CombatService;
import dev.lifesteal.application.PlayerIdentity;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.SessionRegistry;
import dev.lifesteal.domain.CombatRules;
import dev.lifesteal.messaging.Message;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

/** PvP 피해와 사망을 기록한다. */
final class CombatListener implements Listener {

    private final SessionRegistry sessions;
    private final CombatService combat;
    private final Supplier<CombatRules> rules;
    private final DeathSettlement deaths;
    private final Scheduling scheduling;
    private final Feedback feedback;

    CombatListener(
            SessionRegistry sessions,
            CombatService combat,
            Supplier<CombatRules> rules,
            DeathSettlement deaths,
            Scheduling scheduling,
            Feedback feedback) {
        this.sessions = sessions;
        this.combat = combat;
        this.rules = rules;
        this.deaths = deaths;
        this.scheduling = scheduling;
        this.feedback = feedback;
    }

    /** 화살이나 TNT처럼 간접적인 공격도 원인이 플레이어면 PvP로 본다. 메모리에만 기록한다. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)
                || !(event.getDamageSource().getCausingEntity() instanceof Player attacker)
                || event.getFinalDamage() <= 0
                || victim.getUniqueId().equals(attacker.getUniqueId())) {
            return;
        }
        Optional<PlayerSession> hurt = sessions.find(victim.getUniqueId());
        Optional<PlayerSession> hitter = sessions.find(attacker.getUniqueId());
        if (hurt.isEmpty() || hitter.isEmpty()) {
            return;
        }
        CombatService.Tagged tagged = combat.recordHit(hurt.get(), hitter.get());
        if (tagged.victim()) {
            warn(victim.getUniqueId());
        }
        if (tagged.attacker()) {
            warn(attacker.getUniqueId());
        }
    }

    private void warn(UUID playerId) {
        CombatRules current = rules.get();
        if (current.logoutPenalty()) {
            scheduling.onPlayer(playerId, player -> {
                feedback.actionBar(
                        player, Message.COMBAT_TAGGED, current.tagDuration().toSeconds());
                feedback.play(player, Feedback.Cue.COMBAT);
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        sessions.find(player.getUniqueId()).ifPresent(session -> {
            String cause = event.getDamageSource().getDamageType().key().value();
            deaths.settle(session, killer(player, session), cause, WorldPoint.of(player.getLocation()));
        });
    }

    /**
     * Folia의 {@code getKiller()}는 킬러가 다른 리전에 있으면 {@code null}이므로 자체 공격 기록으로 보완한다. UUID와
     * 이름은 어느 스레드에서든 읽을 수 있다.
     */
    private PlayerIdentity killer(Player victim, PlayerSession session) {
        Player killer = victim.getKiller();
        if (killer == null) {
            return combat.killCredit(session).orElse(null);
        }
        return killer.getUniqueId().equals(victim.getUniqueId())
                ? null
                : new PlayerIdentity(killer.getUniqueId(), killer.getName());
    }
}
