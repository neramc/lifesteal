package dev.lifesteal.platform;

import dev.lifesteal.application.GameServices;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.item.CustomRecipes;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.platform.command.LifestealCommands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.util.Collection;
import java.util.List;
import org.bukkit.Server;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import org.slf4j.Logger;

/** 게임 서비스를 Folia 서버에 연결한다. */
public final class ServerIntegration {

    private final JavaPlugin plugin;
    private final LiveSettings settings;
    private final ItemFactory factory;
    private final PlayerSynchronizer synchronizer;
    private final List<Listener> listeners;
    private final LifestealCommands commands;

    public ServerIntegration(JavaPlugin plugin, LiveSettings settings, GameServices services, Logger logger) {
        this.plugin = plugin;
        this.settings = settings;
        this.factory = new ItemFactory(settings, settings.messages());

        Server server = plugin.getServer();
        Scheduling scheduling = new Scheduling(plugin);
        Completions completions = new Completions(logger);
        Feedback feedback = new Feedback(server, scheduling, settings.messages(), settings);
        ItemDelivery delivery =
                new ItemDelivery(scheduling, services.sessions(), services.items(), factory, completions);
        DeathSettlement deaths = new DeathSettlement(
                services.sessions(),
                services.combat(),
                services.transfers(),
                delivery,
                scheduling,
                completions,
                feedback);
        RevivalFlow revivalFlow =
                new RevivalFlow(services.sessions(), services.revivals(), scheduling, completions, feedback);
        this.synchronizer = new PlayerSynchronizer(
                scheduling,
                services.sessions(),
                services.hearts(),
                services.revivals(),
                new RevivalSpawn(server, scheduling, settings, logger),
                completions,
                feedback,
                settings);
        this.listeners = List.of(
                new ConnectionListener(server, services, deaths, synchronizer, completions, feedback),
                new CombatListener(
                        services.sessions(),
                        services.combat(),
                        () -> settings.get().combat(),
                        deaths,
                        scheduling,
                        feedback),
                new ItemListener(
                        services.sessions(), services.hearts(), revivalFlow, scheduling, completions, feedback),
                new CraftingListener(factory, services.items(), completions, feedback));
        this.commands = new LifestealCommands(
                services,
                settings,
                factory,
                delivery,
                revivalFlow,
                synchronizer,
                scheduling,
                completions,
                feedback,
                logger);
    }

    /** 서버 시작 단계에서 한 번만 호출한다. */
    public void register() {
        CustomRecipes.register(plugin.getServer(), settings.atStartup(), factory);
        listeners.forEach(listener -> plugin.getServer().getPluginManager().registerEvents(listener, plugin));
        plugin.getLifecycleManager()
                .registerEventHandler(LifecycleEvents.COMMANDS, event -> commands.register(event.registrar()));
    }

    /** DB 스레드에서 커밋 직후 호출된다. */
    public void onCommitted(Collection<PlayerState> changed) {
        synchronizer.onCommitted(changed);
    }
}
