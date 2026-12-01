package lphy.core.parser.argument;

import lphy.core.model.Value;
import lphy.core.model.annotation.ParameterInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Null values passed to {@link ArgumentUtils#matchingParameterTypes}: since a {@code Value<T[]>}
 * parameter resolves to {@code Object[]}, every array element is type-checked, and a null one must
 * not throw a NullPointerException.
 */
public class MatchingParameterTypesTest {

    // like sort, slice, concatArray, ...: a Value<T[]> parameter
    static class ArrayFunction<T> {
        public ArrayFunction(@ParameterInfo(name = "array", description = "an array") Value<T[]> array) {
        }
    }

    private static boolean matches(Object value) {
        List<Argument> arguments = ArgumentUtils.getArguments(ArrayFunction.class.getConstructors()[0]);
        assertEquals(Object[].class, arguments.getFirst().type);
        Value<?> arg = new Value<>("array", value);
        return ArgumentUtils.matchingParameterTypes(arguments, new Object[]{arg}, Map.of("array", arg), false);
    }

    @Test
    void arrayWithNullElementMatches() {
        assertTrue(matches(new Integer[]{1, null, 3}));
    }

    @Test
    void valueHoldingNullMatches() {
        assertTrue(matches(null));
    }

    @Test
    void scalarDoesNotMatchArray() {
        assertFalse(matches(1));
    }
}
