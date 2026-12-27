package dev.lifesteal.platform.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.lifesteal.application.HeartService;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.SessionRegistry;
import dev.lifesteal.domain.HeartLimits;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.messaging.Messages;
import dev.lifesteal.platform.Completions;
import dev.lifesteal.platform.Scheduling;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.bukkit.entity.Player;

/** 명령어들이 함께 쓰는 인자, 자동 완성, 플레이어 조회. */
final class CommandSupport {

    static final String PLAYER = "이름";
    static final String AMOUNT = "개수";

    private final SessionRegistry sessions;
    private final HeartService hearts;
    private final Messages messages;
    private final Scheduling scheduling;
    private final Completions completions;

    CommandSupport(
            SessionRegistry sessions,
            HeartService hearts,
            Messages messages,
            Scheduling scheduling,
            Completions completions) {
        this.sessions = sessions;
        this.hearts = hearts;
        this.messages = messages;
        this.scheduling = scheduling;
        this.completions = completions;
    }

    Reply reply(CommandContext<CommandSourceStack> context) {
        return Reply.to(context.getSource().getSender(), messages, scheduling);
    }

    /** 플레이어만 실행할 수 있는 명령. 플레이어의 명령은 그 플레이어를 소유한 스레드에서 실행된다. */
    Command<CommandSourceStack> playerOnly(BiConsumer<Player, CommandContext<CommandSourceStack>> action) {
        return context -> {
            if (context.getSource().getSender() instanceof Player player) {
                action.accept(player, context);
                return Command.SINGLE_SUCCESS;
            }
            reply(context).send(Message.PLAYER_ONLY);
            return 0;
        };
    }

    static Command<CommandSourceStack> action(Consumer<CommandContext<CommandSourceStack>> action) {
        return context -> {
            action.accept(context);
            return Command.SINGLE_SUCCESS;
        };
    }

    RequiredArgumentBuilder<CommandSourceStack, String> onlinePlayer() {
        return player((context, builder) -> {
            Stream<String> names =
                    sessions.all().stream().map(session -> session.player().name());
            names.filter(name -> matches(name, builder.getRemaining())).sorted().forEach(builder::suggest);
            return builder.buildFuture();
        });
    }

    static RequiredArgumentBuilder<CommandSourceStack, String> player(
            SuggestionProvider<CommandSourceStack> suggestions) {
        return Commands.argument(PLAYER, StringArgumentType.word()).suggests(suggestions);
    }

    static RequiredArgumentBuilder<CommandSourceStack, Integer> amount(int minimum) {
        return Commands.argument(AMOUNT, IntegerArgumentType.integer(minimum, HeartLimits.ABSOLUTE_MAXIMUM));
    }

    static String playerName(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, PLAYER);
    }

    static int amount(CommandContext<CommandSourceStack> context) {
        return IntegerArgumentType.getInteger(context, AMOUNT);
    }

    static boolean matches(String candidate, String typed) {
        return candidate.toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT));
    }

    /** 접속 중이면 메모리의 상태를, 아니면 DB에서 찾은 상태를 넘긴다. */
    void findState(String name, Reply reply, Consumer<PlayerState> found) {
        Optional<PlayerState> online = sessions.all().stream()
                .filter(session -> session.player().name().equalsIgnoreCase(name))
                .findFirst()
                .flatMap(PlayerSession::state);
        if (online.isPresent()) {
            found.accept(online.get());
            return;
        }
        completions.handle(
                hearts.findByName(name),
                "플레이어 조회 name=" + name,
                state -> state.ifPresentOrElse(found, () -> reply.send(Message.UNKNOWN_PLAYER, name)),
                () -> reply.send(Message.ERROR));
    }
}
