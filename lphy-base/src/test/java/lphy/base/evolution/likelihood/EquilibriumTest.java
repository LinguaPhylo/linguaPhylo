package lphy.base.evolution.likelihood;

import jebl.evolution.sequences.SequenceType;
import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.tree.TimeTree;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.core.simulator.RandomUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the equilibrium (stationary distribution) that PhyloCTMC uses for the root when no root frequencies
 * are given (#604), in two ways:
 * <ol>
 *   <li>it is correct: it matches answers known independently (closed-form equilibria, an independent solver,
 *       and the defining property pi Q = 0);</li>
 *   <li>in common cases it is the same as the previous code, which used row 0 of P(100), so existing scripts
 *       give the same results.</li>
 * </ol>
 */
class EquilibriumTest {

    private static final String TREE = "((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;";

    // ================================================================ 1. the result is correct

    /** Two states, leaving at rates a (0 to 1) and b (1 to 0): the equilibrium is (b, a) / (a + b). */
    @ParameterizedTest(name = "a = {0}, b = 1")
    @ValueSource(doubles = {1.0, 0.25, 1e-6, 1e6, 1e-300})
    void twoStates(double a) {
        double b = 1.0;
        double[] pi = equilibrium(new double[][]{{-a, a}, {b, -b}});
        assertEquals(b / (a + b), pi[0], 1e-15 * Math.max(1, b / (a + b)));
        assertRelative(a / (a + b), pi[1], 1e-12);
    }

    /**
     * A non-reversible cycle 0 -> 1 -> 2 -> 3 -> 0 with different rates r_i: the flow round the cycle is the
     * same at every step, pi_i * r_i = constant, so pi_i is proportional to 1 / r_i.
     */
    @Test
    void cycleWithDifferentRates() {
        double[] r = {1.0, 2.0, 5.0, 0.1};
        int n = r.length;
        double[][] q = new double[n][n];
        for (int i = 0; i < n; i++) {
            q[i][(i + 1) % n] = r[i];
            q[i][i] = -r[i];
        }
        double sum = 0;
        for (double v : r) sum += 1 / v;
        double[] pi = equilibrium(q);
        for (int i = 0; i < n; i++) assertRelative((1 / r[i]) / sum, pi[i], 1e-12);
    }

    /**
     * A birth-death chain (states 0..4, up at rate up_i, down at rate down_i): detailed balance gives
     * pi_{i+1} / pi_i = up_i / down_{i+1}.
     */
    @Test
    void birthDeathChain() {
        double[] up = {2.0, 0.5, 3.0, 1e-4};
        double[] down = {0, 1.0, 4.0, 0.2, 7.0}; // down[0] unused
        int n = down.length;
        double[][] q = new double[n][n];
        for (int i = 0; i < n; i++) {
            if (i < n - 1) q[i][i + 1] = up[i];
            if (i > 0) q[i][i - 1] = down[i];
            q[i][i] = -((i < n - 1 ? up[i] : 0) + (i > 0 ? down[i] : 0));
        }
        double[] expected = new double[n];
        expected[0] = 1;
        double sum = 1;
        for (int i = 1; i < n; i++) {
            expected[i] = expected[i - 1] * up[i - 1] / down[i];
            sum += expected[i];
        }
        double[] pi = equilibrium(q);
        for (int i = 0; i < n; i++) assertRelative(expected[i] / sum, pi[i], 1e-12);
    }

    /**
     * Random Q matrices of 2 to 20 states, with rates spread over several orders of magnitude, some rates 0,
     * and no symmetry (so mostly non-reversible). Compared with an independent solver (Gaussian elimination
     * in this test), and pi Q = 0 must hold.
     */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10})
    void randomQMatchesIndependentSolver(int seed) {
        Random rng = new Random(seed);
        for (int n : new int[]{2, 3, 4, 5, 10, 20}) {
            double[][] q = randomIrreducibleQ(n, rng);
            double[] pi = equilibrium(q);
            double[] reference = gaussianStationary(q);
            for (int i = 0; i < n; i++) assertRelative(reference[i], pi[i], 1e-9);
            assertBalanced(q, pi, "n = " + n);
        }
    }

    /** Multiplying Q by any positive number changes the speed, not the equilibrium. */
    @ParameterizedTest(name = "Q x {0}")
    @ValueSource(doubles = {1e-12, 1e-6, 1e-3, 1e3, 1e6, 1e12})
    void scalingQDoesNotChangeEquilibrium(double c) {
        double[][] q = randomIrreducibleQ(6, new Random(42));
        double[][] scaled = new double[6][6];
        for (int i = 0; i < 6; i++) for (int j = 0; j < 6; j++) scaled[i][j] = c * q[i][j];
        double[] pi = equilibrium(q), piScaled = equilibrium(scaled);
        for (int i = 0; i < 6; i++) assertRelative(pi[i], piScaled[i], 1e-12);
    }

    /** Relabelling the states relabels the equilibrium the same way, so the order of elimination doesn't matter. */
    @Test
    void relabellingStatesRelabelsEquilibrium() {
        int n = 7;
        double[][] q = randomIrreducibleQ(n, new Random(7));
        int[] perm = {3, 6, 0, 5, 1, 4, 2}; // new state i is old state perm[i]
        double[][] permuted = new double[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) permuted[i][j] = q[perm[i]][perm[j]];
        double[] pi = equilibrium(q), piPermuted = equilibrium(permuted);
        for (int i = 0; i < n; i++) assertRelative(pi[perm[i]], piPermuted[i], 1e-12);
    }

    /** Every built-in substitution model: pi Q = 0, pi >= 0, and sum(pi) = 1. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("builtInModels")
    void builtInModelIsBalanced(String model) {
        Double[][] q = builtInQ(model);
        double[] pi = equilibrium(unbox(q));
        assertBalanced(unbox(q), pi, model);
    }

    /**
     * An absorbing state: a chain where every state eventually reaches state 2, and state 2 never leaves.
     * The equilibrium is unique, all of it on state 2, whichever state is absorbing.
     */
    @ParameterizedTest(name = "absorbing state {0}")
    @ValueSource(ints = {0, 1, 2})
    void absorbingState(int absorbing) {
        int n = 3;
        double[][] q = new double[n][n];
        for (int i = 0; i < n; i++) {
            if (i == absorbing) continue;
            int next = (i + 1) % n; // 0 -> 1 -> 2 -> 0, cut at the absorbing state
            q[i][next] = 1.0;
            q[i][i] = -1.0;
        }
        double[] pi = equilibrium(q);
        for (int i = 0; i < n; i++) assertEquals(i == absorbing ? 1.0 : 0.0, pi[i], 1e-15, "state " + i);
    }

    /**
     * Transient states: state 0 leaves to {1, 2} and is never re-entered; {1, 2} is a closed group with
     * rates 1 -> 2 = 3 and 2 -> 1 = 1. The equilibrium is 0 on state 0, and (1/4, 3/4) on {1, 2}.
     */
    @Test
    void transientStateGetsZero() {
        double[][] q = {{-2.0, 1.0, 1.0}, {0.0, -3.0, 3.0}, {0.0, 1.0, -1.0}};
        double[] pi = equilibrium(q);
        assertEquals(0.0, pi[0], 1e-15);
        assertRelative(0.25, pi[1], 1e-12);
        assertRelative(0.75, pi[2], 1e-12);
    }

    // ================================================================ 2. the same as the previous code

    /**
     * Every built-in model: the new equilibrium agrees with the previous code's, row 0 of P(100), as closely
     * as that approximation allowed. The exact equilibrium pi is a weighted average of the rows of P(100)
     * (pi = pi P), so row 0 can be off by at most the largest difference between rows (the "spread").
     * For most models the spread is below 1e-6; for some amino acid models it isn't (see the next test).
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("builtInModels")
    void builtInModelMatchesPreviousCode(String model) {
        PhyloCTMC ctmc = ctmc(new Value<>("Q", builtInQ(model)), null, 1);
        ctmc.setup();
        Double[] now = ctmc.rootFreqs.value();

        double[][] P = previousCode(ctmc, now.length);
        double spread = 0;
        for (int i = 1; i < P.length; i++)
            for (int j = 0; j < P.length; j++) spread = Math.max(spread, Math.abs(P[i][j] - P[0][j]));
        for (int j = 0; j < now.length; j++)
            assertEquals(P[0][j], now[j], spread + 1e-12, model + " state " + j);
    }

    /**
     * Some amino acid models have states that change very slowly, so P(100) hadn't converged and the previous
     * code's root frequencies were off (by up to 1.4e-4 for mtMam). With frequencies given to the model, the
     * equilibrium must be exactly those frequencies, whatever the previous code gave.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"mtREV", "mtMam", "mtArt", "vt", "flu", "wag", "lg"})
    void aminoAcidModelEquilibriumIsItsFrequencies(String model) {
        double[] f = new double[20];
        double sum = 0;
        for (int i = 0; i < 20; i++) sum += (f[i] = 1 + i % 7); // unequal frequencies
        StringBuilder freq = new StringBuilder();
        for (int i = 0; i < 20; i++) freq.append(i == 0 ? "" : ", ").append(f[i] / sum);
        double[] pi = equilibrium(unbox(builtInQ(model + "(freq=[" + freq + "])")));
        for (int i = 0; i < 20; i++) assertRelative(f[i] / sum, pi[i], 1e-12);
    }

    /**
     * Common scripts give the same alignment for the same seed as with the previous code: simulate once with
     * the default root frequencies, and once with the previous code's root frequencies given explicitly.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("commonScripts")
    void sameAlignmentAsPreviousCodeForTheSameSeed(String model, String dataType) {
        Value<Double[][]> Q = new Value<>("Q", builtInQ(model));
        Value<SequenceType> dt = dataType(dataType);
        int L = 2000;

        PhyloCTMC probe = ctmc(Q, null, L);
        probe.setup();
        double[][] P = previousCode(probe, Q.value().length);
        Double[] previousFreqs = new Double[P.length];
        double sum = 0;
        for (int j = 0; j < P.length; j++) sum += P[0][j];
        for (int j = 0; j < P.length; j++) previousFreqs[j] = P[0][j] / sum; // the constructor wants sum = 1 exactly

        RandomUtils.setSeed(123);
        Alignment now = ctmc(Q, null, L, dt).sample().value();
        RandomUtils.setSeed(123);
        Alignment before = ctmc(Q, new Value<>("freq", previousFreqs), L, dt).sample().value();

        for (int i = 0; i < now.ntaxa(); i++)
            for (int j = 0; j < L; j++)
                assertEquals(before.getState(i, j), now.getState(i, j), model + ": taxon " + i + ", site " + j);
    }

    // ================================================================ models and helpers

    /** Common models with their data types: those whose P(100) had converged, so the previous code was right. */
    static Stream<Arguments> commonScripts() {
        return Stream.of(
                Arguments.of("hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])", "nucleotides()"),
                Arguments.of("gtr(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], freq=[0.35, 0.15, 0.2, 0.3])", "nucleotides()"),
                Arguments.of("jukesCantor()", "nucleotides()"),
                Arguments.of("wag()", "aminoAcids()"),
                Arguments.of("lg()", "aminoAcids()"),
                Arguments.of("jtt()", "aminoAcids()"),
                Arguments.of("lewisMK(numStates=2)", "binaryDataType()"),
                Arguments.of("lewisMK(numStates=5)", "standard(numStates=5)"),
                Arguments.of("binaryCovarion(alpha=0.3, s=0.5, vfreq=[0.2, 0.8], hfreq=[0.5, 0.5])", "binaryDataType()"));
    }

    static Stream<String> builtInModels() {
        String f = "freq=[0.1, 0.2, 0.3, 0.4]";
        List<String> models = new ArrayList<>(List.of(
                "jukesCantor()", "k80(kappa=3.0)", "f81(" + f + ")", "hky(kappa=4.0, " + f + ")",
                "tn93(kappa1=2.0, kappa2=6.0, " + f + ")", "gtr(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], " + f + ")",
                "generalTimeReversible(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], " + f + ")",
                "lewisMK(numStates=2)", "lewisMK(numStates=3)", "lewisMK(numStates=5)",
                "generalTimeReversible(rates=[1.0], freq=[0.3, 0.7])",
                "binaryCovarion(alpha=0.3, s=0.5, vfreq=[0.2, 0.8], hfreq=[0.5, 0.5])",
                "obama(modelIndicator=0)"));
        for (String aa : List.of("wag", "jtt", "lg", "dayhoff", "dcmut", "cpREV", "mtREV", "mtMam", "mtArt",
                "blosum62", "vt", "rtREV", "flu", "hivb", "hivw"))
            models.add(aa + "()");
        return models.stream();
    }

    /** The equilibrium PhyloCTMC uses for the root when no root frequencies are given. */
    private static double[] equilibrium(double[][] q) {
        int n = q.length;
        Double[][] boxed = new Double[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) boxed[i][j] = q[i][j];
        PhyloCTMC ctmc = ctmc(new Value<>("Q", boxed), null, 1);
        ctmc.setup();
        Double[] f = ctmc.rootFreqs.value();
        double[] pi = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) {
            pi[i] = f[i];
            assertTrue(pi[i] >= 0, "negative frequency " + pi[i]);
            sum += pi[i];
        }
        assertEquals(1.0, sum, 1e-12, "frequencies don't sum to 1");
        return pi;
    }

    /** The previous code's equilibrium: P(100), from PhyloCTMC's own eigen code; row 0 was used. */
    private static double[][] previousCode(PhyloCTMC ctmc, int n) {
        double[][] P = new double[n][n];
        ctmc.getTransitionProbabilities(100, P);
        return P;
    }

    private static PhyloCTMC ctmc(Value<Double[][]> Q, Value<Double[]> freq, int L) {
        return ctmc(Q, freq, L, null);
    }

    private static PhyloCTMC ctmc(Value<Double[][]> Q, Value<Double[]> freq, int L, Value<SequenceType> dataType) {
        return new PhyloCTMC(tree(), null, freq, Q, null, null, new Value<>("L", L), dataType, null);
    }

    @SuppressWarnings("unchecked")
    private static Value<SequenceType> dataType(String expression) {
        REPL repl = new REPL();
        repl.parse("dt = " + expression + ";");
        return (Value<SequenceType>) lookup(repl, "dt");
    }

    @SuppressWarnings("unchecked")
    private static Value<TimeTree> tree() {
        REPL repl = new REPL();
        repl.parse("psi = newick(tree=\"" + TREE + "\");");
        return (Value<TimeTree>) lookup(repl, "psi");
    }

    @SuppressWarnings("unchecked")
    private static Double[][] builtInQ(String model) {
        REPL repl = new REPL();
        repl.parse("Q = " + model + ";");
        return ((Value<Double[][]>) lookup(repl, "Q")).value();
    }

    private static Value<?> lookup(REPL repl, String id) {
        Value<?> v = repl.getModelDictionary().get(id);
        return v != null ? v : repl.getDataDictionary().get(id);
    }

    private static double[][] unbox(Double[][] q) {
        double[][] d = new double[q.length][q.length];
        for (int i = 0; i < q.length; i++) for (int j = 0; j < q.length; j++) d[i][j] = q[i][j];
        return d;
    }

    /** An irreducible Q: a cycle through all states, plus random rates (some 0) from 1e-3 to 1e3. */
    private static double[][] randomIrreducibleQ(int n, Random rng) {
        double[][] q = new double[n][n];
        for (int i = 0; i < n; i++) {
            double row = 0;
            for (int j = 0; j < n; j++) {
                if (i == j) continue;
                boolean onCycle = j == (i + 1) % n;
                if (onCycle || rng.nextDouble() < 0.6) q[i][j] = Math.pow(10, -3 + 6 * rng.nextDouble());
                row += q[i][j];
            }
            q[i][i] = -row;
        }
        return q;
    }

    /** pi Q = 0, relative to the size of the rates. */
    private static void assertBalanced(double[][] q, double[] pi, String what) {
        int n = q.length;
        for (int j = 0; j < n; j++) {
            double flow = 0, scale = 0;
            for (int i = 0; i < n; i++) {
                flow += pi[i] * q[i][j];
                scale += Math.abs(pi[i] * q[i][j]);
            }
            assertEquals(0.0, flow, 1e-12 * Math.max(scale, 1e-300), what + ": (pi Q)[" + j + "]");
        }
    }

    private static void assertRelative(double expected, double actual, double tolerance) {
        assertEquals(expected, actual, tolerance * Math.abs(expected), "expected " + expected + ", got " + actual);
    }

    /** An independent solver: pi Q = 0 with sum(pi) = 1, by Gaussian elimination with partial pivoting. */
    private static double[] gaussianStationary(double[][] q) {
        int n = q.length;
        double[][] a = new double[n][n + 1];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) a[i][j] = q[j][i];
        for (int j = 0; j < n; j++) a[n - 1][j] = 1.0;
        a[n - 1][n] = 1.0;
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int r = col + 1; r < n; r++) if (Math.abs(a[r][col]) > Math.abs(a[pivot][col])) pivot = r;
            double[] tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp;
            for (int r = 0; r < n; r++) {
                if (r == col) continue;
                double factor = a[r][col] / a[col][col];
                for (int c = col; c <= n; c++) a[r][c] -= factor * a[col][c];
            }
        }
        double[] pi = new double[n];
        for (int i = 0; i < n; i++) pi[i] = a[i][n] / a[i][i];
        return pi;
    }
}
