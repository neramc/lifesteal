package dev.lifesteal.platform;

import dev.lifesteal.config.ConfigurationFiles;
import dev.lifesteal.config.InvalidSettingsException;
import dev.lifesteal.config.Settings;
import dev.lifesteal.messaging.Messages;
import java.util.function.Supplier;

/** 현재 적용 중인 설정과 메시지. 다시 불러오면 한 번에 바뀌고, 문제가 있으면 이전 설정을 유지한다. */
public final class LiveSettings implements Supplier<Settings> {

    private final ConfigurationFiles files;
    private final Messages messages;
    private final Settings atStartup;
    private volatile Settings current;

    public LiveSettings(ConfigurationFiles files) throws InvalidSettingsException {
        this.files = files;
        this.atStartup = files.loadSettings();
        this.current = atStartup;
        this.messages = new Messages(files.loadMessages(atStartup.language()));
    }

    @Override
    public Settings get() {
        return current;
    }

    /** 조합법과 저장소처럼 시작할 때 한 번만 적용되는 값. */
    public Settings atStartup() {
        return atStartup;
    }

    public Messages messages() {
        return messages;
    }

    /**
     * 파일을 읽으므로 서버 스레드에서 호출하지 않는다.
     *
     * @return 재시작해야 적용되는 변경이 남아 있는지 여부
     */
    public synchronized boolean reload() throws InvalidSettingsException {
        Settings next = files.loadSettings();
        messages.reload(files.loadMessages(next.language()));
        current = next;
        return atStartup.requiresRestart(next);
    }
}
