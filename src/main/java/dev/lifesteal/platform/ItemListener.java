package dev.lifesteal.platform;

import dev.lifesteal.application.HeartService;
import dev.lifesteal.application.HeartService.Redemption;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.SessionRegistry;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.item.TokenInventory;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.persistence.TokenRepository;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Switch;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/** 하트와 부활 신호기의 우클릭 사용. */
final class ItemListener implements Listener {

    private final SessionRegistry sessions;
    private final HeartService hearts;
    private final RevivalFlow revival;
    private final Scheduling scheduling;
    private final Completions completions;
    private final Feedback feedback;

    ItemListener(
            SessionRegistry sessions,
            HeartService hearts,
            RevivalFlow revival,
            Scheduling scheduling,
            Completions completions,
            Feedback feedback) {
        this.sessions = sessions;
        this.hearts = hearts;
        this.revival = revival;
        this.scheduling = scheduling;
        this.completions = completions;
        this.feedback = feedback;
    }

    /** 허공을 클릭한 이벤트는 처음부터 취소된 상태로 오므로 {@code ignoreCancelled}를 쓰지 않는다. */
    @EventHandler(priority = EventPriority.HIGH)
    void onUse(PlayerInteractEvent event) {
        if (!event.getAction().isRightClick() || event.useItemInHand() == Event.Result.DENY) {
            return;
        }
        Optional<TokenType> type = ItemFactory.type(event.getItem());
        if (type.isEmpty() || opensBlock(event)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        Optional<ItemToken> token = ItemFactory.token(event.getItem());
        if (token.isEmpty()) {
            player.sendMessage(feedback.text(Message.REDEEM_UNKNOWN_ITEM));
            return;
        }
        switch (type.get()) {
            case HEART -> redeem(player, token.get());
            case REVIVE_BEACON -> revival.showTargets(player.getUniqueId());
        }
    }

    /** 상자, 문, 버튼을 클릭했다면 아이템을 쓰지 않고 블록을 사용한다. 웅크리면 아이템을 쓴다. */
    private static boolean opensBlock(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || event.getPlayer().isSneaking() || event.useInteractedBlock() == Event.Result.DENY) {
            return false;
        }
        BlockData data = block.getBlockData();
        return data instanceof Openable || data instanceof Switch || block.getState(false) instanceof TileState;
    }

    /** 신호기 재료가 블록이어도 설치되어 사라지지 않게 한다. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    void onPlace(BlockPlaceEvent event) {
        if (ItemFactory.type(event.getItemInHand()).isPresent()) {
            event.setCancelled(true);
        }
    }

    /** DB에서 먼저 사용 처리하고 아이템을 지운다. 그사이 나가면 이미 사용된 아이템이 남지만 다시 쓸 수는 없다. */
    private void redeem(Player player, ItemToken token) {
        UUID playerId = player.getUniqueId();
        PlayerSession session = sessions.find(playerId).orElse(null);
        if (session == null || !session.beginUse(token.id())) {
            return;
        }
        UUID operationId = UUID.randomUUID();
        completions.handle(
                hearts.redeem(operationId, playerId, token.id()),
                "하트 사용 operation=" + operationId + " player=" + playerId + " token=" + token.id(),
                redemption -> scheduling.onPlayer(
                        playerId,
                        owner -> {
                            finish(owner, token, redemption);
                            session.endUse(token.id());
                        },
                        () -> session.endUse(token.id())),
                () -> {
                    session.endUse(token.id());
                    feedback.send(playerId, Message.ERROR);
                });
    }

    private void finish(Player player, ItemToken token, Redemption redemption) {
        switch (redemption) {
            case Redemption.Completed(var state) -> {
                TokenInventory.remove(player.getInventory(), token.id());
                player.sendMessage(feedback.text(Message.REDEEM_SUCCESS, state.hearts()));
                feedback.hearts(player, state);
                feedback.play(player, Feedback.Cue.HEART_GAINED);
            }
            case Redemption.InvalidToken(var status) -> {
                if (status == TokenRepository.Status.REDEEMED) {
                    TokenInventory.remove(player.getInventory(), token.id());
                    player.sendMessage(feedback.text(Message.REDEEM_ALREADY_USED));
                } else {
                    player.sendMessage(feedback.text(Message.REDEEM_UNKNOWN_ITEM));
                }
            }
            case Redemption.AtMaximum(var maximum) ->
                player.sendMessage(feedback.text(Message.REDEEM_AT_MAXIMUM, maximum));
            case Redemption.Eliminated() -> player.sendMessage(feedback.text(Message.ELIMINATED));
            case Redemption.Disabled() -> player.sendMessage(feedback.text(Message.WITHDRAW_DISABLED));
        }
    }
}
