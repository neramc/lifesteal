package dev.lifesteal.platform;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import dev.lifesteal.application.GameServices;
import dev.lifesteal.application.ItemService;
import dev.lifesteal.application.PlayerIdentity;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.messaging.Message;
import java.util.UUID;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** 접속, 월드 진입, 퇴장. */
final class ConnectionListener implements Listener {

    private final Server server;
    private final GameServices services;
    private final DeathSettlement deaths;
    private final PlayerSynchronizer synchronizer;
    private final Completions completions;
    private final Feedback feedback;

    ConnectionListener(
            Server server,
            GameServices services,
            DeathSettlement deaths,
            PlayerSynchronizer synchronizer,
            Completions completions,
            Feedback feedback) {
        this.server = server;
        this.services = services;
        this.deaths = deaths;
        this.synchronizer = synchronizer;
        this.completions = completions;
        this.feedback = feedback;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerIdentity identity = new PlayerIdentity(player.getUniqueId(), player.getName());
        services.sessions().open(identity);
        completions.handle(
                synchronizer.load(identity),
                "접속 처리 player=" + identity.id(),
                this::onLoaded,
                () -> feedback.send(identity.id(), Message.LOAD_FAILED));
    }

    private void onLoaded(PlayerState state) {
        if (state.eliminated()) {
            feedback.send(state.id(), Message.ELIMINATION_SELF);
        } else {
            remindDeliveries(state.id());
        }
    }

    private void remindDeliveries(UUID playerId) {
        completions.handle(
                services.items().findDeliveries(playerId),
                "보관된 아이템 확인 player=" + playerId,
                claim -> {
                    if (claim instanceof ItemService.Claim.Available(var tokens) && !tokens.isEmpty()) {
                        feedback.send(playerId, Message.CLAIM_AVAILABLE, tokens.size());
                    }
                },
                () -> {});
    }

    /** Folia는 리스폰 이벤트를 발생시키지 않는다. 리스폰, 차원 이동, 접속은 모두 월드에 추가되는 것으로 감지한다. */
    @EventHandler(priority = EventPriority.MONITOR)
    void onAddToWorld(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Player player) {
            UUID playerId = player.getUniqueId();
            if (services.sessions().find(playerId).isPresent()) {
                synchronizer.schedule(playerId);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        PlayerSession session = services.sessions().find(player.getUniqueId()).orElse(null);
        if (session == null) {
            return;
        }
        if (leftVoluntarily(event.getReason()) && !player.isDead()) {
            services.combat()
                    .logoutOpponent(session)
                    .ifPresent(opponent -> punishCombatLogout(player, session, opponent));
        }
        services.sessions().close(session);
    }

    /** 추방, 서버 종료, 서버 오류로 끊긴 접속은 도망이 아니다. 연결 시간 초과는 회선을 뽑은 것과 구분할 수 없어 도망으로 본다. */
    private boolean leftVoluntarily(PlayerQuitEvent.QuitReason reason) {
        return !server.isStopping()
                && (reason == PlayerQuitEvent.QuitReason.DISCONNECTED
                        || reason == PlayerQuitEvent.QuitReason.TIMED_OUT);
    }

    /** 정산을 먼저 제출한 뒤 죽인다. 이어서 발생하는 사망 이벤트는 같은 생명의 두 번째 처리이므로 무시된다. */
    private void punishCombatLogout(Player player, PlayerSession session, PlayerIdentity opponent) {
        if (deaths.settle(session, opponent, "combat_logout", WorldPoint.of(player.getLocation()))) {
            feedback.broadcast(Message.COMBAT_LOGOUT, session.player().name(), opponent.name());
            // 일반적인 죽음처럼 소지품을 떨어뜨린다.
            player.setHealth(0);
        }
    }
}
