package dev.lifesteal.platform.command;

import static dev.lifesteal.support.TestGame.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.lifesteal.application.GameServices;
import dev.lifesteal.application.PlayerIdentity;
import dev.lifesteal.config.ConfigurationFiles;
import dev.lifesteal.domain.PlayerState;
import dev.lifesteal.item.ItemFactory;
import dev.lifesteal.platform.Completions;
import dev.lifesteal.platform.Feedback;
import dev.lifesteal.platform.LiveSettings;
import dev.lifesteal.platform.Scheduling;
import dev.lifesteal.support.TestGame;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 실제 명령어 트리를 콘솔에서 실행한다. 접속 중인 플레이어가 필요한 동작은 실제 서버에서 검증한다. */
@Tag("sqlite")
class LifestealCommandsTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(LifestealCommandsTest.class);

    @TempDir
    Path directory;

    private final List<String> output = new CopyOnWriteArrayList<>();
    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    private TestGame game;
    private GameServices services;
    private PlayerIdentity alex;

    @BeforeEach
    void open() throws Exception {
        game = new TestGame(directory);
        alex = game.join("Alex");
        LiveSettings settings = new LiveSettings(new ConfigurationFiles(directory, material -> true, LOGGER));
        services = GameServices.create(
                game.database,
                () -> settings.get().rules(),
                () -> settings.get().combat());
        Server server = fake(Server.class, Map.of());
        Plugin plugin = fake(Plugin.class, Map.of("getServer", arguments -> server));
        Scheduling scheduling = new Scheduling(plugin);
        Completions completions = new Completions(LOGGER);
        ItemFactory factory = new ItemFactory(settings, settings.messages());
        LifestealCommands commands = new LifestealCommands(
                services,
                settings,
                factory,
                null,
                null,
                null,
                scheduling,
                completions,
                new Feedback(server, scheduling, settings.messages(), settings),
                LOGGER);
        commands.nodes().forEach(dispatcher.getRoot()::addChild);
    }

    @AfterEach
    void close() {
        game.close();
    }

    /** 필요한 메서드만 응답한다. 나머지는 {@code null}, {@code false}, 0을 반환한다. */
    private static <T> T fake(Class<T> type, Map<String, Function<Object[], Object>> answers) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (proxy, method, arguments) -> {
                    Function<Object[], Object> answer = answers.get(method.getName());
                    if (answer != null) {
                        return answer.apply(arguments);
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return method.getReturnType() == int.class ? 0 : null;
                }));
    }

    private CommandSourceStack console(Set<String> permissions) {
        ConsoleCommandSender sender = fake(
                ConsoleCommandSender.class,
                Map.of(
                        "getName", arguments -> "CONSOLE",
                        "hasPermission", arguments -> permissions.contains(arguments[0]),
                        "sendMessage",
                                arguments -> {
                                    output.add(PlainTextComponentSerializer.plainText()
                                            .serialize((Component) arguments[0]));
                                    return null;
                                }));
        return fake(CommandSourceStack.class, Map.of("getSender", arguments -> sender));
    }

    private CommandSourceStack administrator() {
        return console(Set.of(
                "lifesteal.use",
                "lifesteal.admin.set",
                "lifesteal.admin.give",
                "lifesteal.admin.take",
                "lifesteal.admin.revive",
                "lifesteal.admin.giveitem"));
    }

    /** 명령을 실행하고 DB에 제출된 작업이 모두 끝난 뒤의 출력을 반환한다. */
    private String run(CommandSourceStack source, String command) throws CommandSyntaxException {
        output.clear();
        dispatcher.execute(command, source);
        // 명령 하나는 조회와 변경을 이어서 제출할 수 있으므로 대기열을 두 번 비운다.
        await(game.database.submit(work -> null));
        await(game.database.submit(work -> null));
        return String.join("\n", output);
    }

    private String run(String command) throws CommandSyntaxException {
        return run(administrator(), command);
    }

    @Test
    void administratorsAdjustHeartsWithinTheConfiguredRange() throws Exception {
        assertTrue(run("lifesteal admin set Alex 15").endsWith("Alex님의 하트: 10 → 15"));
        assertTrue(run("lifesteal admin give alex 5").endsWith("Alex님의 하트: 15 → 20"));
        assertTrue(run("lifesteal admin take Alex 1").endsWith("Alex님의 하트: 20 → 19"));
        assertTrue(run("lifesteal admin give Alex 2").contains("허용 범위(0~20)"));
        assertEquals(19, game.state(alex).hearts());
    }

    @Test
    void settingZeroEliminatesAndAdministratorRevivalRestores() throws Exception {
        run("lifesteal admin set Alex 0");
        assertTrue(game.state(alex).eliminated());
        assertTrue(run("hearts Alex").endsWith("Alex님은 탈락한 상태입니다."));
        assertTrue(run("lifesteal admin give Alex 1").contains("먼저 /lifesteal admin revive"));

        assertTrue(run("lifesteal admin revive Alex").endsWith("Alex님을 되살렸습니다."));

        PlayerState revived = game.state(alex);
        assertEquals(5, revived.hearts());
        assertTrue(revived.revivalPending());
        assertTrue(run("lifesteal admin revive Alex").endsWith("Alex님은 탈락한 상태가 아닙니다."));
    }

    @Test
    void grantedItemIsStoredForAnOfflinePlayer() throws Exception {
        assertTrue(run("lifesteal admin giveitem Alex revive_beacon").contains("부활 신호기을(를) 보관했습니다"));
        assertEquals(1, game.queryLong("SELECT COUNT(*) FROM pending_deliveries WHERE delivered_at IS NULL"));

        assertTrue(run("lifesteal admin giveitem Alex diamond").contains("관리자 명령어"));
        assertEquals(1, game.queryLong("SELECT COUNT(*) FROM item_tokens"));
    }

    @Test
    void informationCommandsWorkFromTheConsole() throws Exception {
        game.kill(game.join("Steve"), alex);

        assertTrue(run("hearts Alex").endsWith("Alex님의 하트: 11/20"));
        assertTrue(run("lifesteal stats Alex").contains("처치 1 | 사망 0"));
        assertTrue(run("lifesteal top").contains("1. Alex ❤ 11 처치 1\n 2. Steve ❤ 9 처치 0"));
        assertTrue(run("lifesteal").contains("/lifesteal claim"));
        assertTrue(run("hearts Nobody").contains("Nobody님은 이 서버에 접속한 기록이 없습니다."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hearts", "withdraw 1", "lifesteal stats", "lifesteal claim", "lifesteal revive Alex"})
    void commandsAboutOneselfNeedAPlayer(String command) throws Exception {
        assertTrue(run(command).endsWith("플레이어만 사용할 수 있는 명령어입니다."));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "withdraw 0",
                "withdraw -1",
                "withdraw 1.5",
                "withdraw many",
                "withdraw 99999999999",
                "lifesteal admin set Alex -1",
                "lifesteal admin give Alex 0",
                "lifesteal admin set Alex 513",
                "lifesteal admin set Alex",
                "lifesteal unknown"
            })
    void malformedCommandsAreRejectedBeforeRunning(String command) {
        assertThrows(CommandSyntaxException.class, () -> run(command));
        assertEquals(10, game.state(alex).hearts());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "lifesteal admin set Alex 1",
                "lifesteal admin give Alex 1",
                "lifesteal admin revive Alex",
                "lifesteal admin giveitem Alex heart",
                "lifesteal reload"
            })
    void eachAdministratorCommandNeedsItsOwnPermission(String command) {
        CommandSourceStack onlyTake = console(Set.of("lifesteal.use", "lifesteal.admin.take"));

        assertThrows(CommandSyntaxException.class, () -> run(onlyTake, command));
        assertEquals(10, game.state(alex).hearts());
    }

    @Test
    void helpShowsAdministratorCommandsOnlyToAdministrators() throws Exception {
        assertTrue(run("lifesteal help").contains("관리자 명령어"));
        assertEquals(-1, run(console(Set.of("lifesteal.use")), "lifesteal help").indexOf("관리자"));
        assertThrows(CommandSyntaxException.class, () -> run(console(Set.of()), "hearts Alex"));
        assertNull(dispatcher.getRoot().getChild("ls"));
    }

    @Test
    void suggestionsContainOnlyMatchingPlayers() throws Exception {
        game.setHearts(alex, 0);
        game.join("Steve");
        services.sessions().open(new PlayerIdentity(UUID.randomUUID(), "Sunny"));
        services.sessions().open(new PlayerIdentity(UUID.randomUUID(), "Bora"));

        assertEquals(List.of("Alex"), suggestions("lifesteal revive "));
        assertEquals(List.of("Sunny"), suggestions("hearts s"));
        assertEquals(List.of("revive_beacon"), suggestions("lifesteal admin giveitem Alex r"));
    }

    private List<String> suggestions(String input) {
        return await(dispatcher.getCompletionSuggestions(dispatcher.parse(input, administrator()))).getList().stream()
                .map(Suggestion::getText)
                .toList();
    }
}
