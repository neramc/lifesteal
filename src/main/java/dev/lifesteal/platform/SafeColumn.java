package dev.lifesteal.platform;

import java.util.OptionalInt;
import java.util.function.IntPredicate;

/** 한 x, z 기둥에서 서 있을 수 있는 가장 가까운 높이를 찾는다. */
final class SafeColumn {

    private SafeColumn() {}

    /**
     * @param standable 해당 높이에 발을 두고 설 수 있는지 여부
     * @param minimum 찾을 최저 높이(포함)
     * @param maximum 찾을 최고 높이(포함)
     */
    static OptionalInt nearest(IntPredicate standable, int preferred, int minimum, int maximum) {
        int start = Math.clamp(preferred, minimum, maximum);
        for (int distance = 0; distance <= maximum - minimum; distance++) {
            int above = start + distance;
            if (above <= maximum && standable.test(above)) {
                return OptionalInt.of(above);
            }
            int below = start - distance;
            if (below >= minimum && standable.test(below)) {
                return OptionalInt.of(below);
            }
        }
        return OptionalInt.empty();
    }
}
