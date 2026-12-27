package dev.lifesteal.platform.command;

import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.lifesteal.application.GameServices;
import dev.lifesteal.application.HeartService.Withdrawal;
import dev.lifesteal.application.ItemService;
import dev.lifesteal.application.PlayerSession;
import dev.lifesteal.config.Settings;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.domain.PlayerStatistics;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.platform.Completions;
import dev.lifesteal.platform.Feedback;
import dev.lifesteal.platform.ItemDelivery;
import dev.lifesteal.platform.RevivalFlow;
import dev.lifesteal.platform.Scheduling;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/** 모든 플레이어가 쓰는 명령어. */
final class PlayerCommands {

    private static final String PERMISSION = "lifesteal.use";

    private final CommandSupport support;
    private final GameServices services;
    private final RevivalFlow revivalFlow;
    private final ItemDelivery delivery;
    private final RecipeView recipes;
    private final Scheduling scheduling;
    private final Completions completions;
    private final Feedback feedback;
    private final Supplier<Settings> settings;

    PlayerCommands(
            CommandSupport support,
            GameServices services,
            RevivalFlow revivalFlow,
            ItemDelivery delivery,
            RecipeView recipes,
            Scheduling scheduling,
            Completions completions,
            Feedback feedback,
            Supplier<Settings> settings) {
        this.support = support;
        this.services = services;
        this.revivalFlow = revivalFlow;
        this.delivery = delivery;
        this.recipes = recipes;
        this.scheduling = scheduling;
        this.completions = completions;
        this.feedback = feedback;
        this.settings = settings;
    }

    static boolean allowed(CommandSourceStack source) {
        return source.getSender().hasPermission(PERMISSION);
    }

    LiteralCommandNode<CommandSourceStack> heartsCommand() {
        return literal("hearts")
                .requires(PlayerCommands::allowed)
                .executes(support.playerOnly((player, context) -> withOwnState(
                        player,
                        context,
                        state -> support.reply(context).send(Message.HEARTS_SELF, state.hearts(), maximumHearts()))))
                .then(support.onlinePlayer().executes(CommandSupport.action(this::showHeartsOfOther)))
                .build();
    }

    LiteralCommandNode<CommandSourceStack> withdrawCommand() {
        return literal("withdraw")
                .requires(PlayerCommands::allowed)
                .executes(
                        CommandSupport.action(context -> support.reply(context).send(Message.WITHDRAW_USAGE)))
                .then(CommandSupport.amount(1).executes(support.playerOnly(this::withdraw)))
                .build();
    }

    /** {@code /lifesteal} 아래에 붙는 하위 명령어. */
    List<LiteralCommandNode<CommandSourceStack>> subcommands() {
        return List.of(
                literal("top").executes(CommandSupport.action(this::showTop)).build(),
                literal("stats")
                        .executes(support.playerOnly((player, context) ->
                                withOwnState(player, context, state -> showStats(support.reply(context), state))))
                        .then(support.onlinePlayer().executes(CommandSupport.action(context -> {
                            Reply reply = support.reply(context);
                            support.findState(
                                    CommandSupport.playerName(context), reply, state -> showStats(reply, state));
                        })))
                        .build(),
                literal("recipe")
                        .executes(CommandSupport.action(context -> recipes.show(support.reply(context))))
                        .build(),
                literal("revive")
                        .then(CommandSupport.player(this::suggestEliminated)
                                .executes(support.playerOnly((player, context) ->
                                        revivalFlow.useBeacon(player, CommandSupport.playerName(context)))))
                        .build(),
                literal("claim").executes(support.playerOnly(this::claim)).build());
    }

    private void withOwnState(Player player, CommandContext<CommandSourceStack> context, Consumer<PlayerState> action) {
        Optional<PlayerState> state =
                services.sessions().find(player.getUniqueId()).flatMap(PlayerSession::state);
        state.ifPresentOrElse(action, () -> support.reply(context).send(Message.LOADING));
    }

    private int maximumHearts() {
        return settings.get().rules().hearts().maximum();
    }

    private void showHeartsOfOther(CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        support.findState(CommandSupport.playerName(context), reply, state -> {
            if (state.eliminated()) {
                reply.send(Message.HEARTS_OTHER_ELIMINATED, state.name());
            } else {
                reply.send(Message.HEARTS_OTHER, state.name(), state.hearts(), maximumHearts());
            }
        });
    }

    private void withdraw(Player player, CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        withOwnState(player, context, state -> {
            UUID playerId = state.id();
            UUID operationId = UUID.randomUUID();
            int amount = CommandSupport.amount(context);
            completions.handle(
                    services.hearts().withdraw(operationId, playerId, amount),
                    "하트 인출 operation=" + operationId + " player=" + playerId,
                    withdrawal -> finishWithdrawal(reply, playerId, amount, withdrawal),
                    () -> reply.send(Message.ERROR));
        });
    }

    private void finishWithdrawal(Reply reply, UUID playerId, int amount, Withdrawal withdrawal) {
        switch (withdrawal) {
            case Withdrawal.Completed(var state, var tokens) ->
                scheduling.onPlayer(playerId, player -> {
                    int remaining = delivery.deliver(player, tokens);
                    reply.send(Message.WITHDRAW_SUCCESS, amount, state.hearts());
                    feedback.hearts(player, state);
                    if (remaining > 0) {
                        reply.send(Message.CLAIM_INVENTORY_FULL, remaining);
                    }
                });
            case Withdrawal.Insufficient(var hearts, var withdrawable) ->
                reply.send(Message.WITHDRAW_INSUFFICIENT, withdrawable);
            case Withdrawal.Eliminated() -> reply.send(Message.ELIMINATED);
            case Withdrawal.Disabled() -> reply.send(Message.WITHDRAW_DISABLED);
            case Withdrawal.Duplicate() -> {}
        }
    }

    private void claim(Player player, CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        withOwnState(
                player,
                context,
                state -> completions.handle(
                        services.items().findDeliveries(state.id()),
                        "아이템 수령 player=" + state.id(),
                        claim -> finishClaim(reply, state.id(), claim),
                        () -> reply.send(Message.ERROR)));
    }

    private void finishClaim(Reply reply, UUID playerId, ItemService.Claim claim) {
        switch (claim) {
            case ItemService.Claim.Eliminated() -> reply.send(Message.ELIMINATED);
            case ItemService.Claim.Available(var tokens) when tokens.isEmpty() -> reply.send(Message.CLAIM_NOTHING);
            case ItemService.Claim.Available(var tokens) ->
                scheduling.onPlayer(playerId, player -> {
                    int remaining = delivery.deliver(player, tokens);
                    int received = tokens.size() - remaining;
                    if (received > 0) {
                        reply.send(Message.CLAIM_RECEIVED, received);
                    }
                    if (remaining > 0) {
                        reply.send(Message.CLAIM_INVENTORY_FULL, remaining);
                    }
                });
        }
    }

    private void showTop(CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        completions.handle(
                services.leaderboard().top(),
                "순위 조회",
                top -> {
                    if (top.isEmpty()) {
                        reply.send(Message.TOP_EMPTY);
                        return;
                    }
                    reply.send(Message.TOP_HEADER);
                    int rank = 1;
                    for (PlayerState state : top) {
                        reply.send(
                                Message.TOP_ENTRY,
                                rank++,
                                state.name(),
                                state.hearts(),
                                state.statistics().kills());
                    }
                },
                () -> reply.send(Message.ERROR));
    }

    private static void showStats(Reply reply, PlayerState state) {
        PlayerStatistics statistics = state.statistics();
        reply.send(
                Message.STATS,
                state.name(),
                state.hearts(),
                statistics.kills(),
                statistics.deaths(),
                statistics.heartsGained(),
                statistics.heartsLost(),
                statistics.withdrawals(),
                statistics.revivals(),
                statistics.eliminations());
    }

    /** 탈락한 플레이어 이름만 제안한다. 조회에 실패하면 제안하지 않을 뿐 명령은 그대로 쓸 수 있다. */
    CompletableFuture<Suggestions> suggestEliminated(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        return services.revivals()
                .eliminatedPlayers()
                .thenApply(eliminated -> {
                    eliminated.stream()
                            .map(PlayerState::name)
                            .filter(name -> CommandSupport.matches(name, builder.getRemaining()))
                            .forEach(builder::suggest);
                    return builder.build();
                })
                .exceptionallyCompose(failure -> Suggestions.empty());
    }
}
