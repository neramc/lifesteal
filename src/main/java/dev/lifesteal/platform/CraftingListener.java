package dev.lifesteal.platform;

import dev.lifesteal.application.ItemService;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.messaging.Message;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.block.Crafter;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;

/** 제작한 아이템마다 고유 토큰을 붙이고, 커스텀 아이템이 재료로 사라지지 않게 한다. */
final class CraftingListener implements Listener {

    private final ItemFactory factory;
    private final ItemService items;
    private final Completions completions;
    private final Feedback feedback;

    CraftingListener(ItemFactory factory, ItemService items, Completions completions, Feedback feedback) {
        this.factory = factory;
        this.items = items;
        this.completions = completions;
        this.feedback = feedback;
    }

    /** 커스텀 아이템의 재료가 바닐라 조합법과 같으면(예: 바다의 심장) 재료로 쓰일 수 있으므로 막는다. */
    @EventHandler(priority = EventPriority.HIGH)
    void onPrepare(PrepareItemCraftEvent event) {
        if (containsCustomItem(event.getInventory().getMatrix())) {
            event.getInventory().setResult(null);
        }
    }

    /**
     * 결과 칸의 견본을 토큰이 있는 아이템으로 바꾼다.
     *
     * <p>Shift 클릭이나 버리기는 이벤트 한 번으로 여러 개를 만들 수 있어 두 번째부터 토큰이 붙지 않는다. 그래서 빈손으로 하나씩
     * 꺼내는 클릭만 허용한다.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    void onCraft(CraftItemEvent event) {
        Optional<TokenType> type = ItemFactory.type(event.getCurrentItem());
        if (type.isEmpty()) {
            return;
        }
        HumanEntity crafter = event.getWhoClicked();
        if (event.isShiftClick()
                || !(event.isLeftClick() || event.isRightClick())
                || !event.getCursor().isEmpty()) {
            event.setCancelled(true);
            crafter.sendMessage(feedback.text(Message.CRAFT_ONE_AT_A_TIME));
            return;
        }
        ItemToken token = ItemToken.create(type.get());
        event.setCurrentItem(factory.create(token));
        UUID crafterId = crafter.getUniqueId();
        UUID operationId = UUID.randomUUID();
        completions.handle(
                items.registerCrafted(operationId, token),
                "제작 등록 operation=" + operationId + " player=" + crafterId + " token=" + token.id(),
                ignored -> {},
                () -> feedback.send(crafterId, Message.CRAFT_NOT_REGISTERED));
    }

    /** 자동 제작기는 토큰을 붙일 플레이어 동작이 없으므로 커스텀 아이템을 만들거나 소모하지 못하게 한다. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    void onAutomaticCraft(CrafterCraftEvent event) {
        boolean consumesCustomItem = event.getBlock().getState(false) instanceof Crafter crafter
                && containsCustomItem(crafter.getInventory().getContents());
        if (consumesCustomItem || ItemFactory.type(event.getResult()).isPresent()) {
            event.setCancelled(true);
        }
    }

    private static boolean containsCustomItem(ItemStack[] contents) {
        return Arrays.stream(contents).anyMatch(item -> ItemFactory.type(item).isPresent());
    }
}
