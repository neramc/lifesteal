package dev.lifesteal.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.slf4j.Logger;

/** 데이터 폴더의 설정 파일을 읽는다. 파일이 없으면 기본 파일을 만들고, 있는 파일은 절대 고치지 않는다. */
public final class ConfigurationFiles {

    private static final String SETTINGS_FILE = "config.yml";
    private static final String DEFAULT_MESSAGES_FILE = "messages_ko.yml";

    /** 사용자가 기호를 자유롭게 정하는 구역이라 알 수 없는 키를 경고하지 않는다. */
    private static final String FREE_FORM_SECTION = ".ingredients";

    private final Path directory;
    private final Predicate<Material> isItem;
    private final Logger logger;

    /** @param isItem 아이템으로 존재할 수 있는 재료인지 확인한다. 서버 레지스트리가 필요해 밖에서 받는다. */
    public ConfigurationFiles(Path directory, Predicate<Material> isItem, Logger logger) {
        this.directory = directory;
        this.isItem = isItem;
        this.logger = logger;
    }

    public Settings loadSettings() throws InvalidSettingsException {
        YamlConfiguration defaults = bundled(SETTINGS_FILE);
        try {
            YamlConfiguration config = load(SETTINGS_FILE);
            warnUnknownKeys(SETTINGS_FILE, config, defaults);
            config.setDefaults(defaults);
            return SettingsParser.parse(config, isItem);
        } catch (IOException | InvalidConfigurationException exception) {
            throw new InvalidSettingsException(
                    List.of(SETTINGS_FILE + "을 읽을 수 없습니다: " + firstLine(exception.getMessage())));
        }
    }

    /** 메시지는 하트 계산에 영향을 주지 않으므로, 읽을 수 없으면 경고하고 기본 메시지를 사용한다. */
    public YamlConfiguration loadMessages(String language) {
        String requested = "messages_" + language.split("_", 2)[0].toLowerCase(Locale.ROOT) + ".yml";
        YamlConfiguration defaults = bundled(DEFAULT_MESSAGES_FILE);
        String file = requested;
        if (!requested.equals(DEFAULT_MESSAGES_FILE) && !Files.exists(directory.resolve(requested))) {
            logger.warn("{} 파일이 없어 한국어 메시지를 사용합니다.", requested);
            file = DEFAULT_MESSAGES_FILE;
        }
        try {
            YamlConfiguration messages = load(file);
            warnUnknownKeys(file, messages, defaults);
            messages.setDefaults(defaults);
            return messages;
        } catch (IOException | InvalidConfigurationException exception) {
            logger.warn("{} 파일을 읽을 수 없어 기본 메시지를 사용합니다: {}", file, firstLine(exception.getMessage()));
            return defaults;
        }
    }

    private YamlConfiguration load(String name) throws IOException, InvalidConfigurationException {
        Path file = directory.resolve(name);
        if (Files.notExists(file)) {
            Files.createDirectories(directory);
            try (InputStream resource = resource(name)) {
                Files.copy(resource, file);
            }
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return read(reader);
        }
    }

    private void warnUnknownKeys(String name, YamlConfiguration actual, YamlConfiguration expected) {
        Set<String> unknown = new TreeSet<>(actual.getKeys(true));
        unknown.removeAll(expected.getKeys(true));
        unknown.removeIf(key -> key.contains(FREE_FORM_SECTION));
        if (!unknown.isEmpty()) {
            logger.warn("{}에 알 수 없는 항목이 있어 무시합니다: {}", name, unknown);
        }
    }

    /** JAR에 들어 있는 기본 파일을 읽는다. 빌드가 올바르면 실패하지 않는다. */
    static YamlConfiguration bundled(String name) {
        try (Reader reader = new InputStreamReader(resource(name), StandardCharsets.UTF_8)) {
            return read(reader);
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException("플러그인 JAR의 " + name + "이 손상되었습니다.", exception);
        }
    }

    private static YamlConfiguration read(Reader reader) throws IOException, InvalidConfigurationException {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.load(reader);
        return configuration;
    }

    private static InputStream resource(String name) throws IOException {
        InputStream resource = ConfigurationFiles.class.getResourceAsStream("/" + name);
        if (resource == null) {
            throw new IOException("JAR에 없는 파일입니다: " + name);
        }
        return resource;
    }

    private static String firstLine(String message) {
        return message == null ? "알 수 없는 오류" : message.lines().findFirst().orElse("");
    }
}
