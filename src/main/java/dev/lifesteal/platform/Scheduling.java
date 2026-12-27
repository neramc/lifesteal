package dev.lifesteal.platform;

import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;

/**
 * 작업을 데이터 소유자의 스레드로 보내는 유일한 통로. 어느 스레드에서든 호출할 수 있다.
 *
 * <p>플러그인이 비활성화된 뒤의 요청은 버린다. 유실되면 안 되는 일은 DB에 대기 상태로 남아 있어 다음 접속 때 이어진다.
 */
public final class Scheduling {

    private final Plugin plugin;
    private final Server server;

    public Scheduling(Plugin plugin) {
        this.plugin = plugin;
        this.server = plugin.getServer();
    }

    /** 플레이어를 소유한 스레드에서 다음 틱에 실행한다. 접속 중이 아니면 아무것도 하지 않는다. */
    public void onPlayer(UUID playerId, Consumer<Player> task) {
        onPlayer(playerId, task, () -> {});
    }

    /** @param absent 접속 중이 아니거나 실행하기 전에 나갔을 때 대신 실행한다. 스레드는 정해져 있지 않다. */
    public void onPlayer(UUID playerId, Consumer<Player> task, Runnable absent) {
        Player player = server.getPlayer(playerId);
        if (player == null || !player.getScheduler().execute(plugin, () -> task.accept(player), absent, 1)) {
            absent.run();
        }
    }

    /** 해당 위치의 청크를 소유한 스레드에서 실행한다. 청크를 불러오지 않으므로 작업에서 로드 여부를 확인해야 한다. */
    public void atPoint(WorldPoint point, Consumer<Location> task) {
        World world = server.getWorld(point.worldId());
        if (world == null) {
            return;
        }
        Location location = new Location(world, point.x(), point.y(), point.z());
        submit(() -> server.getRegionScheduler().execute(plugin, location, () -> task.accept(location)));
    }

    public void global(Runnable task) {
        submit(() -> server.getGlobalRegionScheduler().execute(plugin, task));
    }

    /** 파일 읽기처럼 서버 스레드를 막으면 안 되는 작업을 실행한다. */
    public void async(Runnable task) {
        submit(() -> server.getAsyncScheduler().runNow(plugin, scheduled -> task.run()));
    }

    private void submit(Runnable submission) {
        if (!plugin.isEnabled()) {
            return;
        }
        try {
            submission.run();
        } catch (IllegalPluginAccessException exception) {
            // 활성 상태를 확인한 직후 비활성화되었다. 종료 중이므로 버린다.
            plugin.getSLF4JLogger().debug("종료 중에 요청된 작업을 버립니다.", exception);
        }
    }
}
