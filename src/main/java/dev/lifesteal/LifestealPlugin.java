package dev.lifesteal;

import dev.lifesteal.bootstrap.Lifesteal;
import dev.lifesteal.config.InvalidSettingsException;
import dev.lifesteal.persistence.DatabaseException;
import org.bukkit.plugin.java.JavaPlugin;

/** 서버가 호출하는 진입점. */
public final class LifestealPlugin extends JavaPlugin {

    private Lifesteal lifesteal;

    @Override
    public void onEnable() {
        try {
            lifesteal = Lifesteal.start(this);
            getSLF4JLogger().info("Lifesteal을 시작했습니다.");
        } catch (InvalidSettingsException exception) {
            getSLF4JLogger().error("config.yml에 문제가 있어 시작하지 않습니다. 고친 뒤 서버를 다시 시작하세요.");
            exception.problems().forEach(problem -> getSLF4JLogger().error(" - {}", problem));
            getServer().getPluginManager().disablePlugin(this);
        } catch (DatabaseException exception) {
            getSLF4JLogger().error("데이터베이스를 열 수 없어 시작하지 않습니다. 기존 파일은 변경하지 않았습니다.", exception);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (lifesteal != null) {
            lifesteal.stop();
            lifesteal = null;
        }
    }
}
