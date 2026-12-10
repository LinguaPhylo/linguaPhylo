package lphy.base.evolution.likelihood;

import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.tree.TimeTree;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.core.simulator.RandomUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * When no root frequencies are given, PhyloCTMC and SparsePhyloCTMC draw the root state from Q's equilibrium
 * (its stationary distribution). These tests check that the equilibrium they use is exact, however slow
 * Q's rates are (#604).
 */
class DefaultRootFrequenciesTest {

    private static final String TREE = "(A:20.0,B:20.0):0.0;";

    /** Jukes-Cantor with every rate multiplied by the given factor. */
    private static String jukesCantor(double rate) {
        double d = -3 * rate;
        return "[[" + d + ", " + rate + ", " + rate + ", " + rate + "], [" + rate + ", " + d + ", " + rate + ", " + rate +
                "], [" + rate + ", " + rate + ", " + d + ", " + rate + "], [" + rate + ", " + rate + ", " + rate + ", " + d + "]]";
    }

    /**
     * Jukes-Cantor at different speeds, down to 0.001 substitutions per unit, as for a Q written in rates per
     * year. The equilibrium is 1/4 for every state at any speed. The old code approximated it by the
     * distribution after 100 time units from state A, which for slow rates was mostly still A
     * (0.75, 0.08, 0.08, 0.08 at 0.001).
     */
    @ParameterizedTest(name = "rates x {0}")
    @ValueSource(doubles = {1.0, 0.01, 0.001, 1e-6})
    void slowJukesCantor(double rate) {
        for (PhyloCTMC ctmc : bothSimulators(jukesCantor(rate), 1)) {
            Double[] pi = rootFrequencies(ctmc);
            for (Double p : pi) assertEquals(0.25, p, 1e-12, ctmc.getClass().getSimpleName());
        }
    }

    /**
     * A slow Q with unequal equilibrium frequencies: HKY-style rates (kappa = 4) towards
     * frequencies 0.1, 0.2, 0.3, 0.4, at 0.001 substitutions per unit. The equilibrium is those frequencies.
     */
    @Test
    void slowQWithUnequalFrequencies() {
        double[] f = {0.1, 0.2, 0.3, 0.4};
        double kappa = 4.0, scale = 0.001;
        double[][] q = new double[4][4];
        for (int i = 0; i < 4; i++) {
            double row = 0;
            for (int j = 0; j < 4; j++) {
                if (i == j) continue;
                boolean transition = (i + j == 2) || (i + j == 4); // A<->G and C<->T
                q[i][j] = scale * (transition ? kappa : 1.0) * f[j];
                row += q[i][j];
            }
            q[i][i] = -row;
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < 4; i++) {
            sb.append(i == 0 ? "[" : ", [");
            for (int j = 0; j < 4; j++) sb.append(j == 0 ? "" : ", ").append(q[i][j]);
            sb.append("]");
        }
        sb.append("]");

        for (PhyloCTMC ctmc : bothSimulators(sb.toString(), 1)) {
            Double[] pi = rootFrequencies(ctmc);
            for (int i = 0; i < 4; i++) assertEquals(f[i], pi[i], 1e-12, ctmc.getClass().getSimpleName() + " state " + i);
        }
    }

    /** Built-in models are normalized, so they were already fine; their equilibrium must still be exact. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])",
            "gtr(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], freq=[0.35, 0.15, 0.2, 0.3])",
            "lewisMK(numStates=3)"})
    void builtInModels(String model) {
        double[] expected = model.startsWith("hky") ? new double[]{0.1, 0.2, 0.3, 0.4}
                : model.startsWith("gtr") ? new double[]{0.35, 0.15, 0.2, 0.3}
                : new double[]{1 / 3.0, 1 / 3.0, 1 / 3.0};
        Double[] pi = rootFrequencies(bothSimulators(model, 1)[0]);
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], pi[i], 1e-12, model + " state " + i);
    }

    /**
     * The example from #604: Jukes-Cantor at 0.001 per year on a 20-year tree. Each base should make up
     * about 25% of the alignment; the old code gave about 71% A. With 10,000 sites, the standard error of a
     * base's share is at most sqrt(0.25 * 0.75 / 10000) = 0.0043, so allow 4 standard errors.
     */
    @Test
    void slowQAlignmentHasEqualBases() {
        for (PhyloCTMC ctmc : bothSimulators(jukesCantor(0.001), 10_000)) {
            Alignment a = ctmc.sample().value();
            int[] counts = new int[4];
            for (int i = 0; i < a.ntaxa(); i++)
                for (int j = 0; j < a.nchar(); j++) counts[a.getState(i, j)]++;
            double cells = a.ntaxa() * a.nchar();
            for (int s = 0; s < 4; s++)
                assertEquals(0.25, counts[s] / cells, 4 * 0.0043, ctmc.getClass().getSimpleName() + " state " + s);
        }
    }

    /**
     * A covarion model with a tiny switching rate s, as drawn by examples/language/binaryCovarion.lphy from
     * Gamma(shape=0.05). The slow and fast classes are then almost disconnected, but the equilibrium is still
     * vfreq x hfreq = (0.1, 0.4, 0.1, 0.4) for (slow 0, slow 1, fast 0, fast 1), whatever s is. A plain linear
     * solve loses the tiny rates to rounding; the method used must not.
     */
    @ParameterizedTest(name = "s = {0}")
    @ValueSource(doubles = {0.5, 1e-10, 1e-36, 1e-300})
    void covarionWithTinySwitchingRate(double switchRate) {
        String q = "binaryCovarion(alpha=0.3, s=" + switchRate + ", vfreq=[0.2, 0.8], hfreq=[0.5, 0.5])";
        double[] expected = {0.1, 0.4, 0.1, 0.4};
        for (PhyloCTMC ctmc : bothSimulators(q, 1)) {
            Double[] pi = rootFrequencies(ctmc);
            for (int i = 0; i < 4; i++)
                assertEquals(expected[i], pi[i], 1e-12, ctmc.getClass().getSimpleName() + " state " + i);
        }
    }

    /**
     * A Q whose states split into two groups that never reach each other ({A, C} and {G, T}, with rates of
     * exactly 0 between them) has no unique equilibrium, so the simulator must ask for root frequencies
     * instead of guessing.
     */
    @Test
    void qWithoutUniqueEquilibriumAsksForRootFrequencies() {
        String q = "[[-1.0, 1.0, 0.0, 0.0], [1.0, -1.0, 0.0, 0.0], [0.0, 0.0, -1.0, 1.0], [0.0, 0.0, 1.0, -1.0]]";
        PhyloCTMC ctmc = bothSimulators(q, 1)[0];
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, ctmc::setup);
        assertTrue(e.getMessage().contains(AbstractPhyloCTMC.rootFreqParamName), e.getMessage());
    }

    /**
     * A rate that is negative or not a number (NaN, e.g. from 0/0 in a parameter) makes Q invalid. The simulator
     * must say which entry is wrong, instead of returning nonsense root frequencies.
     */
    @ParameterizedTest(name = "rate {0}")
    @ValueSource(strings = {"-0.5", "NaN"})
    void invalidRateIsReported(String rate) {
        double r = Double.parseDouble(rate);
        Double[][] q = {{-1.0, 0.5, 0.5}, {0.5, -1.0, 0.5}, {0.5, r, -1.0}};
        Value<TimeTree> tree = new Value<>("psi", parseTree());
        PhyloCTMC ctmc = new PhyloCTMC(tree, null, null, new Value<>("Q", q), null, null, new Value<>("L", 1), null, null);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, ctmc::setup);
        assertTrue(e.getMessage().contains("Q[2][1] = " + r), e.getMessage());
    }

    // ---------------------------------------------------------------- helpers

    @SuppressWarnings("unchecked")
    private static TimeTree parseTree() {
        REPL repl = new REPL();
        repl.parse("psi = newick(tree=\"" + TREE + "\");");
        return ((Value<TimeTree>) lookup(repl, "psi")).value();
    }


    /** A PhyloCTMC and a SparsePhyloCTMC with the given Q on TREE, with no root frequencies. */
    @SuppressWarnings("unchecked")
    private static PhyloCTMC[] bothSimulators(String q, int L) {
        RandomUtils.setSeed(1);
        REPL repl = new REPL();
        repl.parse("psi = newick(tree=\"" + TREE + "\");\nQ = " + q + ";");
        Value<TimeTree> tree = (Value<TimeTree>) lookup(repl, "psi");
        Value<Double[][]> Q = (Value<Double[][]>) lookup(repl, "Q");
        Value<Integer> len = new Value<>("L", L);
        return new PhyloCTMC[]{
                new PhyloCTMC(tree, null, null, Q, null, null, len, null, null),
                new SparsePhyloCTMC(tree, null, null, Q, null, null, len, null, null)};
    }

    private static Double[] rootFrequencies(PhyloCTMC ctmc) {
        ctmc.setup();
        return ctmc.rootFreqs.value();
    }

    private static Value<?> lookup(REPL repl, String id) {
        Value<?> v = repl.getModelDictionary().get(id);
        return v != null ? v : repl.getDataDictionary().get(id);
    }
}
