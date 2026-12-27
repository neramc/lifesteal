package dev.lifesteal.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

class ConfigurationFilesTest {

    @TempDir
    Path directory;

    private ConfigurationFiles files() {
        return new ConfigurationFiles(directory, material -> true, LoggerFactory.getLogger(getClass()));
    }

    @Test
    void messagesFileIsCreatedOnceAndUserChangesAreKept() throws Exception {
        files().loadMessages("ko_KR");
        Path file = directory.resolve("messages_ko.yml");
        assertTrue(Files.exists(file));

        String edited = "revive:\n  list-empty: 바꾼 문구\n";
        Files.writeString(file, edited);
        var messages = files().loadMessages("ko_KR");

        assertEquals("바꾼 문구", messages.getString("revive.list-empty"));
        assertTrue(messages.getString("general.error").contains("처리하지 못했습니다"));
        assertEquals(edited, Files.readString(file));
    }

    @Test
    void brokenMessagesFallBackToKoreanDefaults() throws Exception {
        Files.writeString(directory.resolve("messages_ko.yml"), "general: [");

        assertTrue(files().loadMessages("ko_KR").getString("general.error").contains("처리하지 못했습니다"));
    }

    @Test
    void missingLanguageFallsBackToKorean() {
        assertTrue(files().loadMessages("en_US").getString("general.error").contains("처리하지 못했습니다"));
    }

    @Test
    void settingsFileIsCreatedAndMissingEntriesUseDefaults() throws Exception {
        assertEquals(20, files().loadSettings().rules().hearts().maximum());

        Files.writeString(directory.resolve("config.yml"), "hearts:\n  maximum: 40\nunknown: 1\n");
        var rules = files().loadSettings().rules();

        assertEquals(40, rules.hearts().maximum());
        assertEquals(10, rules.hearts().starting());
    }

    @Test
    void brokenSettingsAreRejectedAndLeftUntouched() throws Exception {
        Path file = directory.resolve("config.yml");
        String broken = "hearts:\n  starting: [\n";
        Files.writeString(file, broken);

        assertThrows(InvalidSettingsException.class, () -> files().loadSettings());
        assertEquals(broken, Files.readString(file));
    }
}
