package dev.lifesteal.platform;

import dev.lifesteal.application.PlayerIdentity;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.RevivalService;
import dev.lifesteal.application.RevivalService.Revival;
import dev.lifesteal.application.SessionRegistry;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.item.TokenInventory;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.persistence.TokenRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;

/** 부활 신호기로 되살릴 대상을 고르고 사용하는 과정. */
public final class RevivalFlow {

    private final SessionRegistry sessions;
    private final RevivalService revivals;
    private final Scheduling scheduling;
    private final Completions completions;
    private final Feedback feedback;

    public RevivalFlow(
            SessionRegistry sessions,
            RevivalService revivals,
            Scheduling scheduling,
            Completions completions,
            Feedback feedback) {
        this.sessions = sessions;
        this.revivals = revivals;
        this.scheduling = scheduling;
        this.completions = completions;
        this.feedback = feedback;
    }

    void showTargets(UUID viewerId) {
        completions.handle(
                revivals.eliminatedPlayers(),
                "부활 대상 조회 player=" + viewerId,
                targets -> scheduling.onPlayer(viewerId, viewer -> listTargets(viewer, targets)),
                () -> feedback.send(viewerId, Message.ERROR));
    }

    private void listTargets(Player viewer, List<PlayerState> targets) {
        if (targets.isEmpty()) {
            viewer.sendMessage(feedback.text(Message.REVIVE_LIST_EMPTY));
            return;
        }
        viewer.sendMessage(feedback.text(Message.REVIVE_LIST_HEADER));
        for (PlayerState target : targets) {
            viewer.sendMessage(feedback.text(Message.REVIVE_LIST_ENTRY, target.name())
                    .clickEvent(ClickEvent.runCommand("/lifesteal revive " + target.name())));
        }
    }

    /** 인벤토리의 신호기 하나를 사용한다. 플레이어를 소유한 스레드에서만 호출한다. */
    public void useBeacon(Player actor, String targetName) {
        UUID actorId = actor.getUniqueId();
        PlayerSession session = sessions.find(actorId).orElse(null);
        Optional<ItemToken> beacon = TokenInventory.find(actor.getInventory(), TokenType.REVIVE_BEACON);
        if (beacon.isEmpty()) {
            actor.sendMessage(feedback.text(Message.REVIVE_NO_BEACON));
            return;
        }
        UUID tokenId = beacon.get().id();
        if (session == null || !session.beginUse(tokenId)) {
            return;
        }
        UUID operationId = UUID.randomUUID();
        completions.handle(
                revivals.reviveWithBeacon(operationId, actorId, targetName, tokenId),
                "부활 operation=" + operationId + " player=" + actorId + " token=" + tokenId,
                revival -> {
                    announce(session.player(), revival);
                    scheduling.onPlayer(
                            actorId,
                            owner -> {
                                finish(owner, targetName, tokenId, revival);
                                session.endUse(tokenId);
                            },
                            () -> session.endUse(tokenId));
                },
                () -> {
                    session.endUse(tokenId);
                    feedback.send(actorId, Message.ERROR);
                });
    }

    private void announce(PlayerIdentity actor, Revival revival) {
        if (revival instanceof Revival.Completed(var target)) {
            feedback.broadcast(Message.REVIVE_ANNOUNCEMENT, actor.name(), target.name());
        }
    }

    private void finish(Player actor, String targetName, UUID tokenId, Revival revival) {
        switch (revival) {
            case Revival.Completed(var target) -> {
                TokenInventory.remove(actor.getInventory(), tokenId);
                actor.sendMessage(feedback.text(Message.REVIVE_SUCCESS, target.name()));
            }
            case Revival.InvalidToken(var status) -> {
                if (status == TokenRepository.Status.REDEEMED) {
                    TokenInventory.remove(actor.getInventory(), tokenId);
                    actor.sendMessage(feedback.text(Message.REDEEM_ALREADY_USED));
                } else {
                    actor.sendMessage(feedback.text(Message.REDEEM_UNKNOWN_ITEM));
                }
            }
            case Revival.UnknownTarget() -> actor.sendMessage(feedback.text(Message.UNKNOWN_PLAYER, targetName));
            case Revival.NotEliminated(var target) ->
                actor.sendMessage(feedback.text(Message.REVIVE_NOT_ELIMINATED, target.name()));
            case Revival.ActorEliminated() -> actor.sendMessage(feedback.text(Message.ELIMINATED));
            case Revival.Disabled() -> actor.sendMessage(feedback.text(Message.REVIVE_DISABLED));
            case Revival.Duplicate() -> {}
        }
    }
}
