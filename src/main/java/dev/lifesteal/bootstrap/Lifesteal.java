package dev.lifesteal.bootstrap;

import dev.lifesteal.application.GameServices;
import dev.lifesteal.config.ConfigurationFiles;
import dev.lifesteal.config.InvalidSettingsException;
import dev.lifesteal.persistence.Database;
import dev.lifesteal.persistence.Migration;
import dev.lifesteal.platform.LiveSettings;
import dev.lifesteal.platform.ServerIntegration;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;
import org.slf4j.Logger;

/** 설정, 데이터베이스, 서비스, 서버 연동을 순서대로 열고 닫는다. */
public final class Lifesteal {

    private static final String DATABASE_FILE = "lifesteal.db";
    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(10);

    private final Database database;
    private final Logger logger;

    private Lifesteal(Database database, Logger logger) {
        this.database = database;
        this.logger = logger;
    }

    /**
     * 서버 시작 단계에서만 호출한다. 설정이나 데이터베이스에 문제가 있으면 예외를 던진다.
     *
     * @throws dev.lifesteal.persistence.DatabaseException 데이터베이스를 열 수 없을 때
     */
    public static Lifesteal start(JavaPlugin plugin) throws InvalidSettingsException {
        Logger logger = plugin.getSLF4JLogger();
        Path directory = plugin.getDataPath();
        LiveSettings settings = new LiveSettings(new ConfigurationFiles(directory, Material::isItem, logger));
        Database database = Database.open(
                directory.resolve(DATABASE_FILE), settings.get().database(), Clock.systemUTC(), Migration.ALL, logger);
        try {
            GameServices services = GameServices.create(
                    database, () -> settings.get().rules(), () -> settings.get().combat());
            ServerIntegration integration = new ServerIntegration(plugin, settings, services, logger);
            database.onCommit(integration::onCommitted);
            integration.register();
        } catch (RuntimeException exception) {
            database.close(SHUTDOWN_TIMEOUT);
            throw exception;
        }
        return new Lifesteal(database, logger);
    }

    /** 새 요청을 막고, 이미 제출된 사망과 거래를 모두 기록한 뒤 닫는다. */
    public void stop() {
        if (database.close(SHUTDOWN_TIMEOUT)) {
            logger.info("모든 하트 거래를 저장하고 데이터베이스를 닫았습니다.");
        }
    }
}
