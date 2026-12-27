package dev.lifesteal.platform.command;

import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.lifesteal.application.GameServices;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.messaging.Message;
import dev.lifesteal.platform.Completions;
import dev.lifesteal.platform.Feedback;
import dev.lifesteal.platform.ItemDelivery;
import dev.lifesteal.platform.LiveSettings;
import dev.lifesteal.platform.PlayerSynchronizer;
import dev.lifesteal.platform.RevivalFlow;
import dev.lifesteal.platform.Scheduling;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

/** 명령어 트리를 조립하고 등록한다. */
public final class LifestealCommands {

    private final CommandSupport support;
    private final PlayerCommands player;
    private final AdminCommands admin;
    private final Feedback feedback;

    public LifestealCommands(
            GameServices services,
            LiveSettings settings,
            ItemFactory factory,
            ItemDelivery delivery,
            RevivalFlow revivalFlow,
            PlayerSynchronizer synchronizer,
            Scheduling scheduling,
            Completions completions,
            Feedback feedback,
            Logger logger) {
        this.feedback = feedback;
        this.support = new CommandSupport(
                services.sessions(), services.hearts(), settings.messages(), scheduling, completions);
        this.player = new PlayerCommands(
                support,
                services,
                revivalFlow,
                delivery,
                new RecipeView(settings.atStartup(), factory, settings.messages()),
                scheduling,
                completions,
                feedback,
                settings);
        this.admin = new AdminCommands(
                support,
                services,
                factory,
                delivery,
                synchronizer,
                settings,
                scheduling,
                completions,
                feedback,
                logger);
    }

    public void register(Commands registrar) {
        registrar.register(player.heartsCommand(), "하트 확인");
        registrar.register(player.withdrawCommand(), "하트를 아이템으로 바꾸기");
        registrar.register(lifestealCommand(), "Lifesteal 명령어", List.of("ls"));
    }

    /** 별칭을 뺀 최상위 명령어. */
    List<LiteralCommandNode<CommandSourceStack>> nodes() {
        return List.of(player.heartsCommand(), player.withdrawCommand(), lifestealCommand());
    }

    private LiteralCommandNode<CommandSourceStack> lifestealCommand() {
        LiteralCommandNode<CommandSourceStack> root = literal("lifesteal")
                .requires(source -> PlayerCommands.allowed(source) || AdminCommands.allowedAny(source))
                .executes(CommandSupport.action(this::showHelp))
                .then(literal("help").executes(CommandSupport.action(this::showHelp)))
                .build();
        player.subcommands().forEach(root::addChild);
        root.addChild(admin.adminCommand(player::suggestEliminated));
        root.addChild(admin.reloadCommand());
        return root;
    }

    private void showHelp(CommandContext<CommandSourceStack> context) {
        Reply reply = support.reply(context);
        for (Component line : feedback.lines(Message.HELP_PLAYER)) {
            reply.send(line);
        }
        if (AdminCommands.allowedAny(context.getSource())) {
            for (Component line : feedback.lines(Message.HELP_ADMIN)) {
                reply.send(line);
            }
        }
    }
}
