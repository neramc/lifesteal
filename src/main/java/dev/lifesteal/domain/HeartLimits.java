package dev.lifesteal.domain;

/** 하트 수의 허용 범위. 하트 1개는 체력 2다. */
public record HeartLimits(int starting, int minimum, int maximum) {

    /** 최대 체력 속성의 상한(1024)을 넘지 않는 하트 수. */
    public static final int ABSOLUTE_MAXIMUM = 512;

    public HeartLimits {
        if (minimum < 0) {
            throw new IllegalArgumentException("minimum은 0 이상이어야 합니다: " + minimum);
        }
        if (maximum < 1 || maximum > ABSOLUTE_MAXIMUM) {
            throw new IllegalArgumentException("maximum은 1~" + ABSOLUTE_MAXIMUM + " 범위여야 합니다: " + maximum);
        }
        if (starting < Math.max(1, minimum) || starting > maximum) {
            throw new IllegalArgumentException("starting은 1 이상이며 minimum과 maximum 사이여야 합니다: " + starting);
        }
    }
}
