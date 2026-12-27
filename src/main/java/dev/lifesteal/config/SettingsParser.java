package dev.lifesteal.config;

import dev.lifesteal.domain.CombatRules;
import dev.lifesteal.domain.GameRules;
import dev.lifesteal.domain.HeartLimits;
import dev.lifesteal.domain.OverflowPolicy;
import dev.lifesteal.persistence.DatabaseOptions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.sqlite.SQLiteConfig.JournalMode;
import org.sqlite.SQLiteConfig.SynchronousMode;

/**
 * 설정 값을 검증해 {@link Settings}로 바꾼다. 값이 하나라도 잘못되면 모든 문제를 모아 거부한다.
 *
 * <p>잘못된 값을 기본값으로 바꿔 계속하지 않는다. 최대 하트가 잠시라도 기본값으로 돌아가면 접속한 플레이어의 하트가 실제로 줄어들기
 * 때문이다.
 */
public final class SettingsParser {

    /** 바닐라가 마지막 공격자의 처치로 인정하는 시간과 같다. */
    private static final Duration KILL_CREDIT_WINDOW = Duration.ofSeconds(5);

    private static final int GRID_SIZE = 3;
    private static final int MAXIMUM_SECONDS = 30 * 24 * 60 * 60;

    private final Configuration config;
    private final Predicate<Material> isItem;
    private final List<String> problems = new ArrayList<>();

    private SettingsParser(Configuration config, Predicate<Material> isItem) {
        this.config = config;
        this.isItem = isItem;
    }

    /**
     * @param config 빠진 값을 채울 기본값이 연결된 설정
     * @param isItem 아이템으로 존재할 수 있는 재료인지 확인한다
     */
    public static Settings parse(Configuration config, Predicate<Material> isItem) throws InvalidSettingsException {
        SettingsParser parser = new SettingsParser(config, isItem);
        Settings settings = parser.settings();
        if (!parser.problems.isEmpty()) {
            throw new InvalidSettingsException(parser.problems);
        }
        return settings;
    }

    /** 문제가 있으면 {@code null}을 반환하고 {@link #problems}에 이유를 남긴다. */
    private Settings settings() {
        String language = text("settings.language");
        GameRules rules = rules();
        CombatRules combat = new CombatRules(
                flag("combat.enabled"),
                Duration.ofSeconds(integer("combat.tag-seconds", 1, 3600)),
                flag("combat.logout-penalty"),
                KILL_CREDIT_WINDOW);
        GameMode eliminated = choice("elimination.gamemode", List.of(GameMode.SPECTATOR, GameMode.ADVENTURE));
        SpawnSettings spawn = spawn();
        ItemSettings heart = item("heart-item");
        ItemSettings beacon = item("revive-beacon");
        EffectSettings effects = new EffectSettings(
                flag("effects.actionbar"),
                flag("effects.sounds"),
                flag("effects.particles"),
                flag("effects.global-announcements"));
        DatabaseOptions database = database();
        return problems.isEmpty()
                ? new Settings(language, rules, combat, eliminated, spawn, heart, beacon, effects, database)
                : null;
    }

    private GameRules rules() {
        int maximum = integer("hearts.maximum", 1, HeartLimits.ABSOLUTE_MAXIMUM);
        int minimum = integer("hearts.minimum", 0, maximum);
        int starting = integer("hearts.starting", Math.max(1, minimum), maximum);
        int pvpTransfer = integer("hearts.pvp-transfer", 0, maximum);
        int environmentalLoss = integer("hearts.environmental-loss", 0, maximum);
        OverflowPolicy overflow = choice("hearts.overflow-policy", List.of(OverflowPolicy.values()));
        boolean antiFarm = flag("anti-farm.enabled");
        int cooldown = integer("anti-farm.pair-cooldown-seconds", 0, MAXIMUM_SECONDS);
        boolean elimination = flag("elimination.enabled");
        boolean revival = flag("revival.enabled");
        int revivalHearts = integer("revival.starting-hearts", 1, maximum);
        boolean heartItem = flag("heart-item.enabled");
        int reserve = integer("heart-item.minimum-hearts-after-withdrawal", 1, maximum);
        boolean beacon = flag("revive-beacon.enabled");
        if (!problems.isEmpty()) {
            return null;
        }
        return new GameRules(
                new HeartLimits(starting, minimum, maximum),
                pvpTransfer,
                environmentalLoss,
                overflow,
                antiFarm ? Duration.ofSeconds(cooldown) : Duration.ZERO,
                elimination,
                revival,
                revivalHearts,
                heartItem,
                reserve,
                beacon);
    }

    private SpawnSettings spawn() {
        String path = "revival.spawn.";
        return new SpawnSettings(
                flag(path + "use-world-spawn"),
                text(path + "world"),
                decimal(path + "x", 30_000_000),
                decimal(path + "y", 4096),
                decimal(path + "z", 30_000_000),
                (float) decimal(path + "yaw", 360),
                (float) decimal(path + "pitch", 90));
    }

    private DatabaseOptions database() {
        choice("storage.type", List.of("sqlite"));
        JournalMode journalMode = choice("storage.journal-mode", List.of(JournalMode.WAL, JournalMode.DELETE));
        SynchronousMode synchronous =
                choice("storage.synchronous", List.of(SynchronousMode.FULL, SynchronousMode.NORMAL));
        int busyTimeout = integer("storage.busy-timeout-millis", 0, 60_000);
        return new DatabaseOptions(
                journalMode, synchronous, Duration.ofMillis(busyTimeout), DatabaseOptions.DEFAULT.queueCapacity());
    }

    private ItemSettings item(String path) {
        return new ItemSettings(material(path + ".material"), recipe(path + ".recipe"));
    }

    private RecipeSettings recipe(String path) {
        boolean enabled = flag(path + ".enabled");
        String shapePath = path + ".shape";
        List<String> shape = config.getStringList(shapePath);
        Map<Character, Material> ingredients = new HashMap<>();
        if (shape.size() != GRID_SIZE || shape.stream().anyMatch(row -> row.length() != GRID_SIZE)) {
            problems.add(shapePath + ": 세 글자씩 세 줄이어야 합니다.");
        } else if (shape.stream().allMatch(String::isBlank)) {
            problems.add(shapePath + ": 재료가 하나 이상 필요합니다.");
        } else {
            for (char symbol : String.join("", shape).replace(" ", "").toCharArray()) {
                if (!ingredients.containsKey(symbol)) {
                    Material material = material(path + ".ingredients." + symbol);
                    if (material != null) {
                        ingredients.put(symbol, material);
                    }
                }
            }
        }
        return new RecipeSettings(enabled, shape, ingredients);
    }

    private Material material(String path) {
        String name = config.getString(path);
        Material material = name == null ? null : Material.matchMaterial(name);
        if (material == null || !isItem.test(material)) {
            problems.add(path + ": 아이템 이름이 아닙니다: " + name);
            return null;
        }
        return material;
    }

    private int integer(String path, int minimum, int maximum) {
        if (!(config.get(path) instanceof Integer value) || value < minimum || value > maximum) {
            problems.add(path + ": " + minimum + "~" + maximum + " 사이의 정수여야 합니다: " + config.get(path));
            // 이 값을 범위로 쓰는 다른 항목까지 오류로 보고하지 않도록 기본값으로 검사를 이어 간다.
            return config.getDefaults() == null ? minimum : config.getDefaults().getInt(path, minimum);
        }
        return value;
    }

    private double decimal(String path, double magnitude) {
        if (!(config.get(path) instanceof Number value) || !(Math.abs(value.doubleValue()) <= magnitude)) {
            problems.add(path + ": 절댓값이 " + (long) magnitude + " 이하인 숫자여야 합니다: " + config.get(path));
            return 0;
        }
        return value.doubleValue();
    }

    private boolean flag(String path) {
        if (!(config.get(path) instanceof Boolean value)) {
            problems.add(path + ": true 또는 false여야 합니다: " + config.get(path));
            return false;
        }
        return value;
    }

    private String text(String path) {
        if (!(config.get(path) instanceof String value) || value.isBlank()) {
            problems.add(path + ": 비어 있지 않은 문자열이어야 합니다: " + config.get(path));
            return "";
        }
        return value;
    }

    private <T> T choice(String path, List<T> allowed) {
        String name = String.valueOf(config.get(path));
        for (T candidate : allowed) {
            if (candidate.toString().equalsIgnoreCase(name)) {
                return candidate;
            }
        }
        String options = allowed.stream().map(Object::toString).collect(Collectors.joining(", "));
        problems.add(path + ": 다음 중 하나여야 합니다(" + options + "): " + name);
        return allowed.getFirst();
    }
}
