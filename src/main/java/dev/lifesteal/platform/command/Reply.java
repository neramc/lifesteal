package dev.lifesteal.platform.command;

import dev.lifesteal.messaging.Message;
import dev.lifesteal.messaging.Messages;
import dev.lifesteal.platform.Scheduling;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** 명령을 실행한 쪽에 답한다. DB 작업이 끝난 뒤 다른 스레드에서 호출해도 되도록 플레이어는 UUID로만 기억한다. */
final class Reply {

    private final Messages messages;
    private final Consumer<Component> output;

    private Reply(Messages messages, Consumer<Component> output) {
        this.messages = messages;
        this.output = output;
    }

    static Reply to(CommandSender sender, Messages messages, Scheduling scheduling) {
        if (sender instanceof Player player) {
            UUID playerId = player.getUniqueId();
            return new Reply(messages, text -> scheduling.onPlayer(playerId, recipient -> recipient.sendMessage(text)));
        }
        return new Reply(messages, sender::sendMessage);
    }

    void send(Message message, Object... values) {
        output.accept(messages.render(message, values));
    }

    void send(Component text) {
        output.accept(text);
    }
}
