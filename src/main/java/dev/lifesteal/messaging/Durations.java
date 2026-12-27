package dev.lifesteal.messaging;

import java.time.Duration;

/** 남은 시간을 사람이 읽는 한국어로 바꾼다. */
public final class Durations {

    private Durations() {}

    /** 초 단위로 올림한다. 남은 시간이 있는데 "0초"로 보이지 않게 하기 위해서다. */
    public static String format(Duration duration) {
        long seconds = duration.plusMillis(999).toSeconds();
        long hours = seconds / 3600;
        long minutes = seconds % 3600 / 60;
        long rest = seconds % 60;
        StringBuilder text = new StringBuilder();
        if (hours > 0) {
            text.append(hours).append("시간 ");
        }
        if (minutes > 0) {
            text.append(minutes).append("분 ");
        }
        if (rest > 0 || text.isEmpty()) {
            text.append(rest).append("초");
        }
        return text.toString().strip();
    }
}
