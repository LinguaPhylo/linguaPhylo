package lphy.base;

import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.alignment.ContinuousCharacterData;
import lphy.core.codebuilder.CanonicalCodeBuilder;
import lphy.core.model.Generator;
import lphy.core.model.Value;
import lphy.core.model.datatype.IntegerArray2DValue;
import lphy.core.model.datatype.IntegerArrayValue;
import lphy.core.model.datatype.IntegerValue;
import lphy.core.parser.REPL;
import lphy.core.parser.argument.Argument;
import lphy.core.parser.argument.ArgumentUtils;
import lphy.core.simulator.RandomUtils;
import lphy.core.simulator.Sampler;
import lphy.core.spi.LoaderManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An integer literal where an argument is declared as Double, Double[] or Double[][] is read as the equal Double
 * (#594): diffRate=1 means diffRate=1.0, and rates=[1, 2] means rates=[1.0, 2.0].
 */
class IntegerLiteralForDoubleTest {

    // ---------------------------------------------------------------- the scripts in #594

    /** The example in #594: PhyloBrownian's diffRate is a Double, and 1 now means 1.0. */
    @Test
    void phyloBrownianDiffRate() {
        assertSameResult(
                "ψ ~ Coalescent(theta=1.0, n=5);\nx ~ PhyloBrownian(tree=ψ, diffRate=1, y0=0);",
                "ψ ~ Coalescent(theta=1.0, n=5);\nx ~ PhyloBrownian(tree=ψ, diffRate=1.0, y0=0.0);", "x");
    }

    /** k80's kappa is a Double: k80(kappa=2) is the same matrix as k80(kappa=2.0). */
    @Test
    void k80Kappa() {
        assertSameResult("Q = k80(kappa=2);", "Q = k80(kappa=2.0);", "Q");
    }

    /** An integer array where a Double[] is expected: gtr's rates. */
    @Test
    void gtrRatesArray() {
        assertSameResult("Q = gtr(rates=[1, 2, 1, 1, 2, 1], freq=[0.1, 0.2, 0.3, 0.4]);",
                "Q = gtr(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], freq=[0.1, 0.2, 0.3, 0.4]);", "Q");
    }

    // ---------------------------------------------------------------- the generator really gets a Double

    /**
     * The generator holds the Double, and the model graph links that Double to it. Linking the parser's original
     * integer literal would put the Integer back into the generator, and it would fail later, when it reads
     * the value as a Double.
     */
    @Test
    void generatorHoldsAndIsLinkedToTheDouble() {
        REPL repl = new REPL();
        repl.parse("Q = k80(kappa=2);");
        Generator k80 = value(repl, "Q").getGenerator();
        Value<?> kappa = (Value<?>) k80.getParams().get("kappa");
        assertEquals(2.0, kappa.value());
        assertTrue(kappa.getOutputs().contains(k80), "the Double literal must be linked as an input of k80");
    }

    /** Re-sampling a model that uses an integer literal for a Double works, and gives the same as 1.0. */
    @Test
    void resamplingWorks() {
        String withInteger = "ψ ~ Coalescent(theta=1.0, n=5);\nx ~ PhyloBrownian(tree=ψ, diffRate=1, y0=0);";
        String withDouble = "ψ ~ Coalescent(theta=1.0, n=5);\nx ~ PhyloBrownian(tree=ψ, diffRate=1.0, y0=0.0);";
        assertEquals(resample(withDouble), resample(withInteger));
    }

    /** The code builder writes the literal as a Double, and the regenerated script parses. */
    @Test
    void codeBuilderWritesTheDouble() {
        REPL repl = new REPL();
        repl.parse("Q = k80(kappa=2);");
        String code = new CanonicalCodeBuilder().getCode(repl);
        assertTrue(code.contains("kappa=2.0"), code);
        new REPL().parse(code);
    }

    /** Replicates (IID): GaussianRandomWalk's sd and initialMean are Doubles. */
    @Test
    void replicates() {
        assertSameResult("x ~ GaussianRandomWalk(initialMean=0, sd=1, n=5, replicates=3);",
                "x ~ GaussianRandomWalk(initialMean=0.0, sd=1.0, n=5, replicates=3);", "x");
    }

    /** Vector matching: an integer array for a scalar Double argument gives one component per element. */
    @Test
    void vectorMatch() {
        assertSameResult("x ~ GaussianRandomWalk(initialMean=0.0, sd=[1, 2], n=5);",
                "x ~ GaussianRandomWalk(initialMean=0.0, sd=[1.0, 2.0], n=5);", "x");
    }

    // ---------------------------------------------------------------- nothing else changes

    /** An argument declared as Number still gets the Integer: only Double arguments are affected. */
    @Test
    void numberArgumentKeepsTheInteger() {
        REPL repl = new REPL();
        repl.parse("Q = hky(kappa=2, freq=[0.25, 0.25, 0.25, 0.25]);");
        Value<?> kappa = (Value<?>) value(repl, "Q").getGenerator().getParams().get("kappa");
        assertEquals(Integer.valueOf(2), kappa.value());
    }

    /** An argument declared as Integer still gets the Integer. */
    @Test
    void integerArgumentKeepsTheInteger() {
        REPL repl = new REPL();
        repl.parse("ψ ~ Coalescent(theta=1, n=5);");
        Value<?> n = (Value<?>) value(repl, "ψ").getGenerator().getParams().get("n");
        assertEquals(Integer.valueOf(5), n.value());
    }

    /**
     * A named integer is a node of the model that other parts may use, so it is not converted. The error now
     * says what to do.
     */
    @Test
    void namedIntegerIsRejectedWithAHint() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> new REPL().parse("k = 2;\nQ = k80(kappa=k);"));
        String message = rootMessage(e);
        assertTrue(message.contains("'kappa'") && message.contains("'k'") && message.contains("decimal point"), message);
    }

    /** The same for a random integer, which also changes each time the model is re-sampled. */
    @Test
    void randomIntegerIsRejectedWithAHint() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> new REPL().parse("k ~ Poisson(lambda=3.0);\nQ = k80(kappa=k);"));
        assertTrue(rootMessage(e).contains("decimal point"), rootMessage(e));
    }

    // ---------------------------------------------------------------- every registered generator

    /**
     * Every argument of every registered distribution and function that is declared as Double, Double[] or
     * Double[][]: an integer literal of that shape is rejected as it is, and accepted once promoted, as the
     * equal Double.
     */
    @Test
    void everyDoubleArgumentAcceptsAnIntegerLiteral() {
        List<Class<?>> generators = new ArrayList<>();
        generators.addAll(LoaderManager.getAllGenerativeDistributionClasses());
        generators.addAll(LoaderManager.getAllFunctionsClasses());
        int checked = 0;
        for (Class<?> c : generators)
            for (Constructor<?> constructor : c.getConstructors())
                for (Argument argument : ArgumentUtils.getArguments(constructor)) {
                    Value<?> literal = integerLiteralFor(argument.type);
                    if (literal == null) continue;
                    String where = c.getSimpleName() + "." + argument.name + " (" + argument.type.getSimpleName() + ")";
                    List<Argument> one = List.of(argument);
                    Object[] given = {literal};
                    assertFalse(ArgumentUtils.matchingParameterTypes(one, given, null, false), where + " already accepted it");

                    Object[] promoted = ArgumentUtils.promoteIntegerLiterals(one, given);
                    assertTrue(ArgumentUtils.matchingParameterTypes(one, promoted, null, false), where);
                    assertTrue(ArgumentUtils.isPromotionOf(literal, (Value<?>) promoted[0]), where);
                    checked++;
                }
        assertTrue(checked > 100, "only " + checked + " Double arguments found");
    }

    // ---------------------------------------------------------------- helpers

    /** An integer literal with the shape of a Double, Double[] or Double[][] argument; null for other types. */
    private static Value<?> integerLiteralFor(Class<?> type) {
        if (type == Double.class) return new IntegerValue(null, 2);
        if (type == Double[].class) return new IntegerArrayValue(null, new Integer[]{1, 2});
        if (type == Double[][].class) return new IntegerArray2DValue(null, new Integer[][]{{1, 2}, {3, 4}});
        return null;
    }

    /** Both scripts, with the same seed, give the same value for id. */
    private static void assertSameResult(String withInteger, String withDouble, String id) {
        assertEquals(text(run(withDouble, id)), text(run(withInteger, id)));
    }

    private static Object run(String script, String id) {
        RandomUtils.setSeed(42);
        REPL repl = new REPL();
        repl.parse(script);
        return value(repl, id).value();
    }

    private static String resample(String script) {
        RandomUtils.setSeed(42);
        REPL repl = new REPL();
        repl.parse(script);
        List<Value> values = new Sampler(repl).sample(7L);
        List<String> texts = new ArrayList<>();
        for (Value v : values) texts.add(v.getId() + "=" + text(v.value()));
        texts.sort(null);
        return String.join("; ", texts);
    }

    private static String text(Object value) {
        if (value instanceof Object[] array) return Arrays.deepToString(array);
        if (value instanceof Alignment alignment) return alignment.toJSON();
        if (value instanceof ContinuousCharacterData data) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < data.getTaxa().ntaxa(); i++)
                for (int j = 0; j < data.nchar(); j++) sb.append(data.getState(i, j)).append(' ');
            return sb.toString();
        }
        return String.valueOf(value);
    }

    private static Value<?> value(REPL repl, String id) {
        Value<?> v = repl.getModelDictionary().get(id);
        return v != null ? v : repl.getDataDictionary().get(id);
    }

    private static String rootMessage(Throwable e) {
        Throwable c = e;
        while (c.getCause() != null) c = c.getCause();
        return String.valueOf(c.getMessage());
    }
}
