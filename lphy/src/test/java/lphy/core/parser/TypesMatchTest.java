package lphy.core.parser;

import lphy.core.model.Value;
import lphy.core.model.annotation.ParameterInfo;
import lphy.core.parser.argument.Argument;
import lphy.core.parser.argument.ArgumentUtils;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ParserUtils#typesMatch}: which of several constructors with the same argument names
 * can take the given argument values (directly or by vectorization).
 */
public class TypesMatchTest {

    // a generator with a matrix parameter, like PhyloCTMC(Q=...)
    static class MatrixArg {
        public MatrixArg(@ParameterInfo(name = "Q", description = "a matrix") Value<Double[][]> Q,
                         @ParameterInfo(name = "L", description = "a length", optional = true) Value<Integer> L) {
        }
    }

    private static boolean matches(Object q, Object l) {
        List<Argument> arguments = ArgumentUtils.getArguments(MatrixArg.class.getConstructors()[0]);
        return ParserUtils.typesMatch(arguments, new Object[]{
                q == null ? null : new Value<>("Q", q),
                l == null ? null : new Value<>("L", l)});
    }

    @Test
    void directMatch() {
        assertTrue(matches(new Double[][]{{-1.0, 1.0}, {1.0, -1.0}}, 10));
    }

    @Test
    void vectorMatch() {
        // an array of matrices fits a matrix parameter element-wise
        assertTrue(matches(new Double[][][]{{{-1.0, 1.0}, {1.0, -1.0}}}, new Integer[]{10, 20}));
    }

    @Test
    void wrongTypeDoesNotMatch() {
        assertFalse(matches("not a matrix", 10));
        // one argument that fits by vectorization does not excuse another that does not fit at all
        assertFalse(matches("not a matrix", new Integer[]{10, 20}));
    }

    @Test
    void valueHoldingNullMatches() {
        // a Value holding null fits any reference type, and must not throw a NullPointerException
        assertTrue(assertDoesNotThrow(() -> matches(new Double[][]{{-1.0, 1.0}, {1.0, -1.0}}, null)));
        List<Argument> arguments = ArgumentUtils.getArguments(MatrixArg.class.getConstructors()[0]);
        assertTrue(assertDoesNotThrow(() -> ParserUtils.typesMatch(arguments,
                new Object[]{new Value<Double[][]>("Q", (Double[][]) null), new Value<>("L", 10)})));
    }
}
