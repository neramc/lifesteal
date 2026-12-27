package dev.lifesteal.item;

import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.TokenType;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** 플레이어 인벤토리에서 토큰을 찾고 지운다. 해당 플레이어를 소유한 스레드에서만 호출한다. */
public final class TokenInventory {

    private TokenInventory() {}

    /** 손에 든 아이템을 먼저 찾는다. */
    public static Optional<ItemToken> find(PlayerInventory inventory, TokenType type) {
        Optional<ItemToken> held = ItemFactory.token(inventory.getItemInMainHand());
        if (held.isPresent() && held.get().type() == type) {
            return held;
        }
        for (ItemStack item : inventory.getContents()) {
            Optional<ItemToken> token = ItemFactory.token(item);
            if (token.isPresent() && token.get().type() == type) {
                return token;
            }
        }
        return Optional.empty();
    }

    public static Set<UUID> tokenIds(PlayerInventory inventory) {
        Set<UUID> found = new HashSet<>();
        for (ItemStack item : inventory.getContents()) {
            ItemFactory.token(item).ifPresent(token -> found.add(token.id()));
        }
        return found;
    }

    /** 갑옷과 보조 손을 뺀 빈칸 수. */
    public static int freeSlots(PlayerInventory inventory) {
        int free = 0;
        for (ItemStack item : inventory.getStorageContents()) {
            if (item == null || item.isEmpty()) {
                free++;
            }
        }
        return free;
    }

    /** 같은 토큰을 가진 아이템을 모두 지운다. 복제된 아이템이 남지 않게 하기 위해서다. */
    public static void remove(PlayerInventory inventory, UUID tokenId) {
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            Optional<ItemToken> token = ItemFactory.token(contents[slot]);
            if (token.isPresent() && token.get().id().equals(tokenId)) {
                inventory.setItem(slot, null);
            }
        }
    }
}
