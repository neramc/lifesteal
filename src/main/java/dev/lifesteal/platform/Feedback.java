package dev.lifesteal.platform;

import dev.lifesteal.config.EffectSettings;
import dev.lifesteal.config.Settings;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.messaging.Messages;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Particle;
import org.bukkit.Server;
import org.bukkit.entity.Player;

/** 메시지, 소리, 입자로 결과를 알린다. {@link Player}를 받는 메서드는 그 플레이어를 소유한 스레드에서만 호출한다. */
public final class Feedback {

    /** 상황별 소리와 입자. */
    public enum Cue {
        HEART_GAINED("entity.player.levelup", 1.4f, Particle.HEART),
        HEART_LOST("entity.wither.hurt", 0.8f, null),
        ELIMINATED("entity.wither.death", 1f, null),
        REVIVED("item.totem.use", 1f, Particle.TOTEM_OF_UNDYING),
        COMBAT("block.note_block.bass", 0.8f, null);

        private final Sound sound;
        private final Particle particle;

        Cue(String sound, float pitch, Particle particle) {
            this.sound = Sound.sound(Key.key(sound), Sound.Source.PLAYER, 0.6f, pitch);
            this.particle = particle;
        }
    }

    private static final int PARTICLE_COUNT = 24;

    private final Server server;
    private final Scheduling scheduling;
    private final Messages messages;
    private final Supplier<Settings> settings;

    public Feedback(Server server, Scheduling scheduling, Messages messages, Supplier<Settings> settings) {
        this.server = server;
        this.scheduling = scheduling;
        this.messages = messages;
        this.settings = settings;
    }

    public Component text(Message message, Object... values) {
        return messages.render(message, values);
    }

    public List<Component> lines(Message message) {
        return messages.lines(message);
    }

    /** 어느 스레드에서든 호출할 수 있다. */
    public void send(UUID playerId, Message message, Object... values) {
        Component text = messages.render(message, values);
        scheduling.onPlayer(playerId, player -> player.sendMessage(text));
    }

    /** 어느 스레드에서든 호출할 수 있다. 공지가 꺼져 있으면 보내지 않는다. */
    public void broadcast(Message message, Object... values) {
        if (settings.get().effects().announcements()) {
            Component text = messages.render(message, values);
            scheduling.global(() -> server.sendMessage(text));
        }
    }

    /** 어느 스레드에서든 호출할 수 있다. */
    public void announceElimination(PlayerState eliminated) {
        broadcast(Message.ELIMINATION_ANNOUNCEMENT, eliminated.name());
        Component text = messages.render(Message.ELIMINATION_SELF);
        scheduling.onPlayer(eliminated.id(), player -> {
            player.sendMessage(text);
            play(player, Cue.ELIMINATED);
        });
    }

    public void actionBar(Player player, Message message, Object... values) {
        if (settings.get().effects().actionBar()) {
            player.sendActionBar(messages.render(message, values));
        }
    }

    public void hearts(Player player, PlayerState state) {
        actionBar(
                player,
                Message.HEARTS_ACTION_BAR,
                state.hearts(),
                settings.get().rules().hearts().maximum());
    }

    public void play(Player player, Cue cue) {
        EffectSettings effects = settings.get().effects();
        if (effects.sounds()) {
            player.playSound(cue.sound, Sound.Emitter.self());
        }
        if (effects.particles() && cue.particle != null) {
            player.getWorld()
                    .spawnParticle(
                            cue.particle,
                            player.getLocation().add(0, player.getHeight() / 2, 0),
                            PARTICLE_COUNT,
                            0.4,
                            0.6,
                            0.4,
                            0.1);
        }
    }
}
