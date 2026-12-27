package dev.lifesteal.platform.command;

import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.lifesteal.application.GameServices;
import dev.lifesteal.application.HeartService.Adjustment;
import dev.lifesteal.application.HeartService.AdjustmentKind;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.application.RevivalService.Revival;
import dev.lifesteal.config.InvalidSettingsException;
import dev.lifesteal.domain.ItemToken;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.platform.Completions;
import dev.lifesteal.platform.Feedback;
import dev.lifesteal.platform.ItemDelivery;
import dev.lifesteal.platform.LiveSettings;
import dev.lifesteal.platform.PlayerSynchronizer;
import dev.lifesteal.platform.Scheduling;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.entity.Player;
import org.slf4j.Logger;

/** 관리자 명령어. 각 명령은 별도 권한을 요구하고, 실행한 내용은 콘솔에 남는다. */
final class AdminCommands {

    private static final String PERMISSION = "lifesteal.admin.";
    private static final String ITEM = "아이템";

    private final CommandSupport support;
    private final GameServices services;
    private final ItemFactory factory;
    private final ItemDelivery delivery;
    private final PlayerSynchronizer synchronizer;
    private final LiveSettings settings;
    private final Scheduling scheduling;
    private final Completions completions;
    private final Feedback feedback;
    private final Logger logger;

    AdminCommands(
            CommandSupport support,
            GameServices services,
            ItemFactory factory,
            ItemDelivery delivery,
            PlayerSynchronizer synchronizer,
            LiveSettings settings,
            Scheduling scheduling,
            Completions completions,
            Feedback feedback,
            Logger logger) {
        this.support = support;
        this.services = services;
        this.factory = factory;
        this.delivery = delivery;
        this.synchronizer = synchronizer;
        this.settings = settings;
        this.scheduling = scheduling;
        this.completions = completions;
        this.feedback = feedback;
        this.logger = logger;
    }

    static Predicate<CommandSourceStack> allowed(String action) {
        return source -> source.getSender().hasPermission(PERMISSION + action);
    }

    /** 관리자 권한이 하나라도 있으면 도움말에 관리자 명령어를 보여 준다. */
    static boolean allowedAny(CommandSourceStack source) {
        return List.of("set", "give", "take", "revive", "giveitem", "reload").stream()
                .anyMatch(action -> allowed(action).test(source));
    }

    LiteralCommandNode<CommandSourceStack> adminCommand(SuggestionProvider<CommandSourceStack> eliminatedPlayers) {
        return literal("admin")
                .requires(AdminCommands::allowedAny)
                .then(adjustment("set", AdjustmentKind.SET, 0))
                .then(adjustment("give", AdjustmentKind.GIVE, 1))
                .then(adjustment("take", AdjustmentKind.TAKE, 1))
                .then(literal("revive")
                        .requires(allowed("revive"))
                        .then(CommandSupport.player(eliminatedPlayers).executes(CommandSupport.action(this::revive))))
                .then(literal("giveitem")
                        .requires(allowed("giveitem"))
                        .then(support.onlinePlayer()
                                .then(argument(ITEM, StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            for (TokenType type : TokenType.values()) {
                                                String name = commandName(type);
                                                if (CommandSupport.matches(name, builder.getRemaining())) {
                                                    builder.suggest(name);
                                                }
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(CommandSupport.action(this::giveItem)))))
                .build();
    }

    LiteralCommandNode<CommandSourceStack> reloadCommand() {
        return literal("reload")
                .requires(allowed("reload"))
                .executes(CommandSupport.action(this::reload))
                .build();
    }

    private LiteralArgumentBuilder<CommandSourceStack> adjustment(String name, AdjustmentKind kind, int minimum) {
        return literal(name)
                .requires(allowed(name))
                .then(support.onlinePlayer()
                        .then(CommandSupport.amount(minimum)
                                .executes(CommandSupport.action(context -> adjust(context, kind)))));
    }

    private void adjust(CommandContext<CommandSourceStack> context, AdjustmentKind kind) {
        Reply reply = support.reply(context);
        String administrator = context.getSource().getSender().getName();
        int amount = CommandSupport.amount(context);
        support.findState(CommandSupport.playerName(context), reply, target -> {
            UUID operationId = UUID.randomUUID();
            completions.handle(
                    services.hearts().adjust(operationId, target.id(), kind, amount),
                    "하트 조정 operation=" + operationId + " player=" + target.id(),
                    adjustment -> {
                        logger.info(
                                "{}의 하트 조정: operation={} player={} {} {} → {}",
                                administrator,
                                operationId,
                                target.id(),
                                kind,
                                amount,
                                adjustment.getClass().getSimpleName());
                        finishAdjustment(reply, adjustment);
                    },
                    () -> reply.send(Message.ERROR));
        });
    }

    private void finishAdjustment(Reply reply, Adjustment adjustment) {
        switch (adjustment) {
            case Adjustment.Completed(var before, var after) -> {
                reply.send(Message.ADMIN_ADJUSTED, after.name(), before.hearts(), after.hearts());
                if (after.eliminated()) {
                    feedback.announceElimination(after);
                } else {
                    scheduling.onPlayer(after.id(), player -> feedback.hearts(player, after));
                }
            }
            case Adjustment.OutOfRange(var current, var minimum, var maximum) ->
                reply.send(Message.ADMIN_OUT_OF_RANGE, minimum, maximum, current);
            case Adjustment.Eliminated(var state) -> reply.send(Message.ADMIN_TARGET_ELIMINATED, state.name());
            case Adjustment.Duplicate() -> {}
        }
    }

    private void revive(CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        String targetName = CommandSupport.playerName(context);
        String administrator = context.getSource().getSender().getName();
        UUID actorId = context.getSource().getSender() instanceof Player player ? player.getUniqueId() : null;
        UUID operationId = UUID.randomUUID();
        completions.handle(
                services.revivals().reviveAsAdministrator(operationId, actorId, targetName),
                "관리자 부활 operation=" + operationId,
                revival -> {
                    logger.info(
                            "{}의 부활 명령: operation={} target={} → {}",
                            administrator,
                            operationId,
                            targetName,
                            revival.getClass().getSimpleName());
                    finishRevival(reply, targetName, revival);
                },
                () -> reply.send(Message.ERROR));
    }

    private void finishRevival(Reply reply, String targetName, Revival revival) {
        switch (revival) {
            case Revival.Completed(var target) -> {
                feedback.broadcast(Message.REVIVE_ANNOUNCEMENT_ADMIN, target.name());
                reply.send(Message.REVIVE_SUCCESS, target.name());
            }
            case Revival.UnknownTarget() -> reply.send(Message.UNKNOWN_PLAYER, targetName);
            case Revival.NotEliminated(var target) -> reply.send(Message.REVIVE_NOT_ELIMINATED, target.name());
            // 신호기를 쓰지 않는 부활에서는 나오지 않는 결과다.
            case Revival.ActorEliminated _, Revival.InvalidToken _, Revival.Disabled _, Revival.Duplicate _ ->
                reply.send(Message.ERROR);
        }
    }

    private void giveItem(CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        String administrator = context.getSource().getSender().getName();
        TokenType type = tokenType(StringArgumentType.getString(context, ITEM));
        if (type == null) {
            for (var line : feedback.lines(Message.HELP_ADMIN)) {
                reply.send(line);
            }
            return;
        }
        support.findState(CommandSupport.playerName(context), reply, target -> {
            UUID operationId = UUID.randomUUID();
            completions.handle(
                    services.items().grant(operationId, type, target.id()),
                    "아이템 지급 operation=" + operationId + " player=" + target.id(),
                    token -> {
                        logger.info(
                                "{}의 아이템 지급: operation={} player={} type={} token={}",
                                administrator,
                                operationId,
                                target.id(),
                                type,
                                token.id());
                        deliverGrant(reply, target, token);
                    },
                    () -> reply.send(Message.ERROR));
        });
    }

    private void deliverGrant(Reply reply, PlayerState target, ItemToken token) {
        Runnable pending = () -> reply.send(Message.ADMIN_ITEM_PENDING, target.name(), factory.name(token.type()));
        scheduling.onPlayer(
                target.id(),
                player -> {
                    if (delivery.deliver(player, List.of(token)) == 0) {
                        reply.send(Message.ADMIN_ITEM_DELIVERED, target.name(), factory.name(token.type()));
                        feedback.send(target.id(), Message.CLAIM_RECEIVED, 1);
                    } else {
                        pending.run();
                        feedback.send(target.id(), Message.CLAIM_AVAILABLE, 1);
                    }
                },
                pending);
    }

    static String commandName(TokenType type) {
        return type.name().toLowerCase(Locale.ROOT);
    }

    static TokenType tokenType(String name) {
        for (TokenType type : TokenType.values()) {
            if (commandName(type).equalsIgnoreCase(name)) {
                return type;
            }
        }
        return null;
    }

    private void reload(CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        scheduling.async(() -> {
            try {
                boolean restartRequired = settings.reload();
                reply.send(Message.RELOAD_SUCCESS);
                if (restartRequired) {
                    reply.send(Message.RELOAD_RESTART_REQUIRED);
                }
                for (PlayerSession session : services.sessions().all()) {
                    completions.logFailure(
                            synchronizer.load(session.player()),
                            "설정 갱신 후 동기화 player=" + session.player().id());
                }
            } catch (InvalidSettingsException exception) {
                reply.send(Message.RELOAD_REJECTED);
                exception.problems().forEach(problem -> reply.send(Message.RELOAD_PROBLEM, problem));
            }
        });
    }
}
