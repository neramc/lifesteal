package dev.lifesteal.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.lifesteal.domain.OverflowPolicy;
import dev.lifesteal.domain.TokenType;
import dev.lifesteal.persistence.DatabaseOptions;
import dev.lifesteal.support.RulesBuilder;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SettingsParserTest {

    private final YamlConfiguration config = new YamlConfiguration();

    SettingsParserTest() {
        config.setDefaults(ConfigurationFiles.bundled("config.yml"));
    }

    private Settings parse() throws InvalidSettingsException {
        return SettingsParser.parse(config, material -> material != Material.AIR);
    }

    private List<String> problems() {
        return assertThrows(InvalidSettingsException.class, this::parse).problems();
    }

    @Test
    void bundledFileMatchesTheDocumentedDefaults() throws Exception {
        Settings settings = parse();

        assertEquals("ko_KR", settings.language());
        assertEquals(RulesBuilder.defaults(), settings.rules());
        assertTrue(settings.combat().enabled());
        assertTrue(settings.combat().logoutPenalty());
        assertEquals(Duration.ofSeconds(15), settings.combat().tagDuration());
        assertEquals(GameMode.SPECTATOR, settings.eliminatedGameMode());
        assertEquals(DatabaseOptions.DEFAULT, settings.database());
        assertEquals(new EffectSettings(true, true, true, true), settings.effects());
        assertTrue(settings.revivalSpawn().useWorldSpawn());
        assertEquals(
                new RecipeSettings(
                        true,
                        List.of("DGD", "GNG", "DGD"),
                        Map.of('D', Material.DIAMOND_BLOCK, 'G', Material.GOLD_BLOCK, 'N', Material.NETHER_STAR)),
                settings.heartItem().recipe());
        assertTrue(settings.craftable(TokenType.HEART));
        assertTrue(settings.craftable(TokenType.REVIVE_BEACON));
    }

    @ParameterizedTest
    @CsvSource({
        "hearts.starting, 0",
        "hearts.starting, 21",
        "hearts.minimum, -1",
        "hearts.maximum, 0",
        "hearts.maximum, 513",
        "hearts.pvp-transfer, -1",
        "anti-farm.pair-cooldown-seconds, -1",
        "revival.starting-hearts, 0",
        "revival.starting-hearts, 21",
        "combat.tag-seconds, 0",
        "heart-item.minimum-hearts-after-withdrawal, 0",
    })
    void numbersOutOfRangeAreRejected(String path, int value) {
        config.set(path, value);

        assertTrue(
                problems().getFirst().startsWith(path + ":"), () -> problems().toString());
    }

    @ParameterizedTest
    @CsvSource({
        "hearts.maximum, twenty",
        "hearts.overflow-policy, EXPLODE",
        "elimination.gamemode, SURVIVAL",
        "elimination.enabled, maybe",
        "storage.type, mysql",
        "storage.journal-mode, OFF",
        "storage.synchronous, OFF",
        "heart-item.material, NOT_A_MATERIAL",
        "heart-item.material, AIR",
        "revival.spawn.y, high",
    })
    void valuesOfTheWrongKindAreReportedOnce(String path, String value) {
        config.set(path, value);

        List<String> problems = problems();

        assertEquals(1, problems.size(), problems::toString);
        assertTrue(problems.getFirst().startsWith(path + ":"), problems::toString);
    }

    @Test
    void everyProblemIsReportedTogether() {
        config.set("hearts.starting", 0);
        config.set("effects.sounds", "loud");
        config.set("storage.type", "mysql");

        assertEquals(3, problems().size());
    }

    @Test
    void nonFiniteCoordinatesAreRejected() {
        config.set("revival.spawn.x", Double.NaN);

        assertEquals(1, problems().size());
    }

    @Test
    void recipeCanUseOtherSymbolsAndEmptySlots() throws Exception {
        config.set("heart-item.recipe.shape", List.of(" X ", "XYX", " X "));
        config.set("heart-item.recipe.ingredients.X", "EMERALD");
        config.set("heart-item.recipe.ingredients.Y", "minecraft:apple");

        assertEquals(
                Map.of('X', Material.EMERALD, 'Y', Material.APPLE),
                parse().heartItem().recipe().ingredients());
    }

    @Test
    void malformedRecipesAreRejected() {
        config.set("heart-item.recipe.shape", List.of("DGD", "GNG"));
        config.set("revive-beacon.recipe.shape", List.of("   ", "   ", "   "));
        assertEquals(2, problems().size());

        config.set("heart-item.recipe.shape", List.of("DGD", "GZG", "DGD"));
        assertTrue(problems().getFirst().startsWith("heart-item.recipe.ingredients.Z:"));
    }

    @Test
    void disabledAntiFarmHasNoCooldown() throws Exception {
        config.set("anti-farm.enabled", false);

        assertEquals(Duration.ZERO, parse().rules().pairCooldown());
    }

    @Test
    void choicesIgnoreLetterCase() throws Exception {
        config.set("hearts.overflow-policy", "discard");

        assertEquals(OverflowPolicy.DISCARD, parse().rules().overflowPolicy());
    }

    @Test
    void onlyStorageAndRecipesRequireARestart() throws Exception {
        Settings before = parse();
        config.set("hearts.maximum", 30);
        config.set("combat.tag-seconds", 30);
        assertFalse(before.requiresRestart(parse()));

        config.set("storage.synchronous", "NORMAL");
        assertTrue(before.requiresRestart(parse()));

        config.set("storage.synchronous", "FULL");
        config.set("revival.enabled", false);
        assertTrue(before.requiresRestart(parse()));
    }
}
