package dev.lifesteal.messaging;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class MessagesTest {

    private final YamlConfiguration source = YamlConfiguration.loadConfiguration(
            new InputStreamReader(Messages.class.getResourceAsStream("/messages_ko.yml"), StandardCharsets.UTF_8));
    private final Messages messages = new Messages(source);

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private List<String> templates(Message message) {
        return source.isList(message.key())
                ? source.getStringList(message.key())
                : List.of(source.getString(message.key()));
    }

    @Test
    void everyMessageHasTextAndEveryTextIsUsed() {
        Set<String> expected = new TreeSet<>(Set.of("prefix"));
        Arrays.stream(Message.values()).map(Message::key).forEach(expected::add);
        Set<String> actual = new TreeSet<>(source.getKeys(true));
        actual.removeIf(source::isConfigurationSection);

        assertEquals(expected, actual);
    }

    @ParameterizedTest
    @EnumSource(Message.class)
    void textUsesOnlyKnownPlaceholders(Message message) {
        TagResolver.Builder allowed = TagResolver.builder().resolver(Placeholder.parsed("prefix", ""));
        message.placeholders().forEach(name -> allowed.resolver(Placeholder.unparsed(name, "값")));
        MiniMessage strictTags = MiniMessage.miniMessage();
        Pattern leftover = Pattern.compile("<[a-z_-]+>");

        for (String template : templates(message)) {
            String text = plain(assertDoesNotThrow(() -> strictTags.deserialize(template, allowed.build())));
            assertFalse(leftover.matcher(text).find(), () -> message + ": " + text);
        }
    }

    @ParameterizedTest
    @EnumSource(Message.class)
    void everyPlaceholderAppearsInTheText(Message message) {
        String text = String.join("\n", templates(message));
        Set<String> missing = new HashSet<>(message.placeholders());
        missing.removeIf(name -> text.contains("<" + name + ">"));

        assertEquals(Set.of(), missing);
    }

    @Test
    void valuesAreInsertedInOrder() {
        String text = plain(messages.render(Message.HEARTS_OTHER, "Alice", 9, 20));

        assertTrue(text.endsWith("Alice님의 하트: 9/20"), text);
    }

    @Test
    void valuesAreNeverInterpretedAsTags() {
        String text = plain(messages.render(Message.UNKNOWN_PLAYER, "<red><click:run_command:'/op me'>x"));

        assertTrue(text.contains("<red><click:run_command:'/op me'>x"), text);
    }

    @Test
    void wrongNumberOfValuesIsAProgrammingError() {
        assertThrows(IllegalArgumentException.class, () -> messages.render(Message.HEARTS_SELF, 1));
    }

    @ParameterizedTest
    @CsvSource({"0, 0초", "1, 1초", "999, 1초", "1000, 1초", "59001, 1분", "572000, 9분 32초", "3601000, 1시간 1초"})
    void durationsAreRoundedUpToSeconds(long millis, String expected) {
        assertEquals(expected, Durations.format(Duration.ofMillis(millis)));
    }
}
