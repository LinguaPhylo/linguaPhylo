package lphy.base.evolution.alignment;

import lphy.base.evolution.datatype.Binary;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SimpleAlignmentTest {

    @Test
    void setStateRejectsStateCount() {
        SimpleAlignment a = new SimpleAlignment(Map.of("t1", 0), 1, Binary.getInstance());
        int n = Binary.getInstance().getStateCount(); // 0, 1, ?, -

        assertDoesNotThrow(() -> a.setState(0, 0, n - 1));
        assertThrows(IllegalArgumentException.class, () -> a.setState(0, 0, n));
    }
}
