package dev.lifesteal.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Location;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ItemDeliveryTest {

    /** 기어가거나 헤엄치는 플레이어의 높이. 가장 낮은 자세다. */
    private static final double LOWEST_PLAYER_HEIGHT = 0.6;

    private static final double ITEM_HEIGHT = 0.25;

    @Test
    @DisplayName("떨어뜨린 아이템은 바닥이나 천장 블록이 아니라 죽은 플레이어가 있던 공간에서 생긴다")
    void dropsInsideTheSpaceThePlayerOccupied() {
        Location feet = new Location(null, 601.5, -60, 0.5);

        Location drop = ItemDelivery.dropLocation(feet);

        assertEquals(feet.getX(), drop.getX());
        assertEquals(feet.getZ(), drop.getZ());
        assertTrue(drop.getY() > feet.getY(), "바닥 블록 속에서 생기면 서버가 아이템을 옆으로 밀어낸다");
        assertTrue(drop.getY() + ITEM_HEIGHT < feet.getY() + LOWEST_PLAYER_HEIGHT);
    }
}
