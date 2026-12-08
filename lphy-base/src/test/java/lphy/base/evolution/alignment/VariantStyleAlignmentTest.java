package lphy.base.evolution.alignment;

import lphy.base.evolution.datatype.Binary;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VariantStyleAlignmentTest {

    @Test
    void setStateRejectsStateCount() {
        SimpleAlignment root = new SimpleAlignment(Map.of("root", 0), 1, Binary.getInstance());
        VariantStyleAlignment a = new VariantStyleAlignment(Map.of("t1", 0), root, new HashMap<>());
        int n = Binary.getInstance().getStateCount(); // 0, 1, ?, -

        assertDoesNotThrow(() -> a.setState(0, 0, n - 1));
        assertThrows(IllegalArgumentException.class, () -> a.setState(0, 0, n));
    }
}
