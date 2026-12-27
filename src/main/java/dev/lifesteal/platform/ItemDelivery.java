package dev.lifesteal.platform;

import dev.lifesteal.application.DeliveryPlan;
import dev.lifesteal.application.ItemService;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.SessionRegistry;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.item.TokenInventory;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;

/**
 * 발급된 토큰을 물리 아이템으로 만든다.
 *
 * <p>순서는 항상 "아이템 놓기 → 플레이어 데이터 저장 → 배송 완료 커밋"이다. 중간에 서버가 멈추면 아이템이 다시 배송될 수는 있어도
 * 사라지지는 않는다. 같은 토큰의 아이템이 두 개 생겨도 DB가 한 번만 사용하게 한다.
 */
public final class ItemDelivery {

    private final Scheduling scheduling;
    private final SessionRegistry sessions;
    private final ItemService items;
    private final ItemFactory factory;
    private final Completions completions;

    public ItemDelivery(
            Scheduling scheduling,
            SessionRegistry sessions,
            ItemService items,
            ItemFactory factory,
            Completions completions) {
        this.scheduling = scheduling;
        this.sessions = sessions;
        this.items = items;
        this.factory = factory;
        this.completions = completions;
    }

    /**
     * 들어가는 만큼 인벤토리에 넣는다. 플레이어를 소유한 스레드에서만 호출한다.
     *
     * @return 넣지 못해 배송 대기 상태로 남은 개수
     */
    public int deliver(Player player, List<ItemToken> tokens) {
        PlayerSession session = sessions.find(player.getUniqueId()).orElse(null);
        // 죽은 플레이어의 인벤토리는 리스폰할 때 비워지므로 넣지 않는다.
        if (session == null || player.isDead()) {
            return tokens.size();
        }
        PlayerInventory inventory = player.getInventory();
        DeliveryPlan plan = DeliveryPlan.of(
                tokens,
                TokenInventory.tokenIds(inventory),
                TokenInventory.freeSlots(inventory),
                session::beginDelivery);
        for (ItemToken token : plan.create()) {
            inventory.setItem(inventory.firstEmpty(), factory.create(token));
        }
        if (!plan.settled().isEmpty()) {
            player.saveData();
            confirm(plan.settled());
        }
        return plan.remaining();
    }

    /**
     * 토큰을 월드에 떨어뜨린다. 청크가 로드되어 있지 않거나 떨어뜨리자마자 사라질 위치면 배송 대기 상태로 남긴다.
     *
     * @param recipientId 떨어뜨리지 못했을 때 수령할 플레이어
     * @param finished 떨어뜨렸는지 여부를 받는다
     */
    void drop(WorldPoint point, UUID recipientId, List<ItemToken> tokens, Consumer<Boolean> finished) {
        scheduling.atPoint(point, location -> {
            if (!canHoldItems(location)) {
                finished.accept(false);
                return;
            }
            PlayerSession recipient = sessions.find(recipientId).orElse(null);
            Location dropLocation = dropLocation(location);
            for (ItemToken token : tokens) {
                if (recipient == null || recipient.beginDelivery(token.id())) {
                    location.getWorld().dropItem(dropLocation, factory.create(token), item -> {
                        // 용암이나 폭발로 죽었을 때 하트가 바로 타 버리지 않게 한다.
                        item.setInvulnerable(true);
                        // 절벽이나 용암 옆에서 튀어 나가지 않게 한다.
                        item.setVelocity(new Vector());
                    });
                }
            }
            confirm(tokens.stream().map(ItemToken::id).toList());
            finished.accept(true);
        });
    }

    /**
     * 플레이어의 발 위치에서 아이템을 떨어뜨릴 위치를 구한다. {@code dropItemNaturally}는 높이를 무작위로 낮춰 아이템을 바닥 블록 속에
     * 만들고, 그러면 서버가 아이템을 몇 블록 옆으로 밀어낸다.
     */
    static Location dropLocation(Location feet) {
        return feet.clone().add(0, 0.3, 0);
    }

    private static boolean canHoldItems(Location location) {
        World world = location.getWorld();
        return location.getY() >= world.getMinHeight()
                && world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    private void confirm(List<UUID> tokenIds) {
        completions.logFailure(items.confirmDelivered(tokenIds), "배송 완료 기록 tokens=" + tokenIds);
    }
}
