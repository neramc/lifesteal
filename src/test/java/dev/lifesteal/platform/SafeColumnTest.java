package dev.lifesteal.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SafeColumnTest {

    private static OptionalInt nearest(Set<Integer> standable, int preferred) {
        return SafeColumn.nearest(standable::contains, preferred, -63, 318);
    }

    @Test
    void preferredHeightWinsWhenItIsSafe() {
        assertEquals(OptionalInt.of(64), nearest(Set.of(63, 64, 65), 64));
    }

    @Test
    void closestSafeHeightIsChosen() {
        assertEquals(OptionalInt.of(61), nearest(Set.of(61, 70), 64));
        assertEquals(OptionalInt.of(66), nearest(Set.of(10, 66), 64));
    }

    @Test
    void searchStaysInsideTheWorld() {
        assertEquals(OptionalInt.of(318), nearest(Set.of(318, 319), 1000));
        assertEquals(OptionalInt.of(-63), nearest(Set.of(-64, -63), -500));
    }

    @Test
    void columnWithoutSafeHeightIsEmpty() {
        assertEquals(OptionalInt.empty(), nearest(Set.of(), 64));
    }
}
