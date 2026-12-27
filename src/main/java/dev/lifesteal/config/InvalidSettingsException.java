package dev.lifesteal.config;

import java.util.List;

/** 설정 파일을 사용할 수 없다. 발견한 문제를 모두 담는다. */
public final class InvalidSettingsException extends Exception {

    private final List<String> problems;

    public InvalidSettingsException(List<String> problems) {
        super(String.join(" / ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
