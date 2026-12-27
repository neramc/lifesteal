package dev.lifesteal.platform;

import java.util.UUID;
import org.bukkit.Location;

/** 스레드 경계를 넘길 수 있는 위치. {@link Location}은 가변이고 월드를 참조하므로 보관하지 않는다. */
public record WorldPoint(UUID worldId, double x, double y, double z) {

    public static WorldPoint of(Location location) {
        return new WorldPoint(location.getWorld().getUID(), location.getX(), location.getY(), location.getZ());
    }
}
