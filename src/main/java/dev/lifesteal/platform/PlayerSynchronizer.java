package dev.lifesteal.platform;

import dev.lifesteal.application.HeartService;
import dev.lifesteal.application.PlayerIdentity;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.RevivalService;
import dev.lifesteal.application.SessionRegistry;
import dev.lifesteal.config.Settings;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.messaging.Message;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;

/**
 * 커밋된 상태를 실제 플레이어에게 맞춘다. 전달받은 값이 아니라 실행 시점의 최신 스냅샷을 적용하므로, 순서가 바뀌거나 여러 번 실행해도
 * 결과가 같다.
 */
public final class PlayerSynchronizer {

    private static final double HEALTH_PER_HEART = 2;
    private static final int FULL_FOOD = 20;

    private final Scheduling scheduling;
    private final SessionRegistry sessions;
    private final HeartService hearts;
    private final RevivalService revivals;
    private final RevivalSpawn spawn;
    private final Completions completions;
    private final Feedback feedback;
    private final Supplier<Settings> settings;

    PlayerSynchronizer(
            Scheduling scheduling,
            SessionRegistry sessions,
            HeartService hearts,
            RevivalService revivals,
            RevivalSpawn spawn,
            Completions completions,
            Feedback feedback,
            Supplier<Settings> settings) {
        this.scheduling = scheduling;
        this.sessions = sessions;
        this.hearts = hearts;
        this.revivals = revivals;
        this.spawn = spawn;
        this.completions = completions;
        this.feedback = feedback;
        this.settings = settings;
    }

    /** 최신 상태를 불러와 반영한다. 접속할 때와, 최대 하트 설정이 바뀌었을 수 있는 설정 갱신 뒤에 호출한다. */
    public CompletableFuture<PlayerState> load(PlayerIdentity player) {
        return hearts.join(player).thenApply(state -> {
            // 바뀐 것이 없으면 커밋 알림이 오지 않으므로 직접 반영한다.
            sessions.publish(state);
            schedule(state.id());
            return state;
        });
    }

    /** DB 스레드에서 커밋 직후 호출된다. */
    public void onCommitted(Collection<PlayerState> changed) {
        for (PlayerState state : changed) {
            if (sessions.find(state.id()).isPresent()) {
                sessions.publish(state);
                schedule(state.id());
            }
        }
    }

    public void schedule(UUID playerId) {
        scheduling.onPlayer(playerId, this::apply);
    }

    private void apply(Player player) {
        PlayerSession session = sessions.find(player.getUniqueId()).orElse(null);
        if (session == null) {
            return;
        }
        if (!player.isDead()) {
            session.markAlive();
        }
        session.state().ifPresent(state -> apply(player, session, state));
    }

    private void apply(Player player, PlayerSession session, PlayerState state) {
        AttributeInstance maximumHealth = player.getAttribute(Attribute.MAX_HEALTH);
        double target = Math.max(1, state.hearts()) * HEALTH_PER_HEART;
        if (maximumHealth.getBaseValue() != target) {
            maximumHealth.setBaseValue(target);
        }
        if (player.isDead()) {
            // 나머지는 리스폰해 월드에 다시 추가될 때 적용한다.
            return;
        }
        if (player.getHealth() > maximumHealth.getValue()) {
            player.setHealth(maximumHealth.getValue());
        }
        if (state.eliminated()) {
            enforceElimination(player);
        } else if (state.revivalPending() && session.beginRevival()) {
            revive(player, session);
        }
    }

    private void enforceElimination(Player player) {
        GameMode expected = settings.get().eliminatedGameMode();
        if (player.getGameMode() != expected) {
            player.setGameMode(expected);
        }
    }

    private void revive(Player player, PlayerSession session) {
        player.setGameMode(GameMode.SURVIVAL);
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(FULL_FOOD);
        player.setFireTicks(0);
        player.setFallDistance(0);
        spawn.moveToSpawn(player.getUniqueId(), arrived -> {
            session.state().ifPresent(state -> feedback.send(state.id(), Message.REVIVE_SELF, state.hearts()));
            feedback.play(arrived, Feedback.Cue.REVIVED);
            // 여기까지 오지 못하고 나가면 대기 상태가 남아 다음 접속 때 처음부터 다시 적용한다.
            completions.handle(
                    revivals.confirmApplied(arrived.getUniqueId()),
                    "부활 적용 확인 player=" + arrived.getUniqueId(),
                    ignored -> session.endRevival(),
                    () -> {});
        });
    }
}
