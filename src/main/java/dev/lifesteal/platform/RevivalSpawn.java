package dev.lifesteal.platform;

import dev.lifesteal.config.Settings;
import dev.lifesteal.config.SpawnSettings;
import java.util.EnumSet;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

/** 부활한 플레이어를 설정한 위치로 옮긴다. */
final class RevivalSpawn {

    /** 통과할 수 있지만 서 있으면 다치거나 다른 곳으로 옮겨지는 블록. */
    private static final Set<Material> HAZARDS = EnumSet.of(
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.LAVA,
            Material.WATER,
            Material.POWDER_SNOW,
            Material.SWEET_BERRY_BUSH,
            Material.WITHER_ROSE,
            Material.COBWEB,
            Material.NETHER_PORTAL,
            Material.END_PORTAL);

    private static final Set<Material> HARMFUL_FLOORS =
            EnumSet.of(Material.MAGMA_BLOCK, Material.CACTUS, Material.CAMPFIRE, Material.SOUL_CAMPFIRE);

    private final Server server;
    private final Scheduling scheduling;
    private final Supplier<Settings> settings;
    private final Logger logger;

    RevivalSpawn(Server server, Scheduling scheduling, Supplier<Settings> settings, Logger logger) {
        this.server = server;
        this.scheduling = scheduling;
        this.settings = settings;
        this.logger = logger;
    }

    /**
     * 목적지 청크를 비동기로 불러와 안전한 높이를 찾은 뒤 이동시킨다.
     *
     * @param arrived 이동을 마친 뒤 플레이어를 소유한 스레드에서 실행한다. 이동에 실패해도 실행하고, 중간에 나가면 실행하지 않는다.
     */
    void moveToSpawn(UUID playerId, Consumer<Player> arrived) {
        Location target = target();
        target.getWorld().getChunkAtAsync(target).whenComplete((chunk, failure) -> {
            if (failure != null) {
                logger.warn("부활 위치의 청크를 불러오지 못해 플레이어 {}을(를) 제자리에 둡니다.", playerId, failure);
                scheduling.onPlayer(playerId, arrived);
                return;
            }
            scheduling.atPoint(WorldPoint.of(target), location -> {
                adjustHeight(location);
                location.setYaw(target.getYaw());
                location.setPitch(target.getPitch());
                scheduling.onPlayer(playerId, player -> move(player, location, arrived));
            });
        });
    }

    private void move(Player player, Location destination, Consumer<Player> arrived) {
        UUID playerId = player.getUniqueId();
        player.teleportAsync(destination).whenComplete((moved, failure) -> {
            if (failure != null || !moved) {
                logger.warn("부활한 플레이어 {}을(를) 이동시키지 못했습니다.", playerId, failure);
            }
            scheduling.onPlayer(playerId, arrived);
        });
    }

    private Location target() {
        SpawnSettings spawn = settings.get().revivalSpawn();
        World world = spawn.useWorldSpawn() ? null : server.getWorld(spawn.world());
        if (world != null) {
            return new Location(world, spawn.x(), spawn.y(), spawn.z(), spawn.yaw(), spawn.pitch());
        }
        if (!spawn.useWorldSpawn()) {
            logger.warn("부활 위치의 월드 {}이(가) 없어 기본 스폰을 사용합니다.", spawn.world());
        }
        return server.getRespawnWorld().getSpawnLocation().toCenterLocation();
    }

    /** 청크를 소유한 스레드에서만 호출한다. */
    private void adjustHeight(Location location) {
        World world = location.getWorld();
        int x = location.getBlockX();
        int z = location.getBlockZ();
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            return;
        }
        OptionalInt height = SafeColumn.nearest(
                y -> standable(world, x, y, z),
                location.getBlockY(),
                world.getMinHeight() + 1,
                world.getMaxHeight() - 2);
        if (height.isEmpty()) {
            logger.warn("부활 위치 {}, {}에 안전한 곳이 없어 설정한 높이를 그대로 사용합니다.", x, z);
        } else if (height.getAsInt() != location.getBlockY()) {
            // 설정한 높이가 그대로 안전하면 반 블록 같은 소수 부분을 유지한다.
            location.setY(height.getAsInt());
        }
    }

    private static boolean standable(World world, int x, int y, int z) {
        Block floor = world.getBlockAt(x, y - 1, z);
        return floor.isSolid()
                && !HARMFUL_FLOORS.contains(floor.getType())
                && isFree(world.getBlockAt(x, y, z))
                && isFree(world.getBlockAt(x, y + 1, z));
    }

    private static boolean isFree(Block block) {
        return block.isPassable() && !HAZARDS.contains(block.getType());
    }
}
