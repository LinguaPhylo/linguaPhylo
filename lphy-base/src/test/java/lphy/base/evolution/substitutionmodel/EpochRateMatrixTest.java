package lphy.base.evolution.substitutionmodel;

import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.likelihood.PhyloCTMC;
import lphy.base.evolution.likelihood.TransitionProbability;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.base.parser.newick.NewickASTVisitor;
import lphy.base.parser.newick.NewickLexer;
import lphy.base.parser.newick.NewickParser;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.core.vectorization.array.DoubleArray3D;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link EpochRateMatrix} / {@link EpochRateModel}, and PhyloCTMC with an epoch rate model as Q.
 */
public class EpochRateMatrixTest {

    static final double TOL = 1e-9;

    // two different non-reversible 4-state rate matrices (rows sum to 0)
    static final Double[][] Q_A = {
            {-1.0, 0.5, 0.3, 0.2},
            {0.1, -0.6, 0.4, 0.1},
            {0.2, 0.2, -0.7, 0.3},
            {0.6, 0.1, 0.1, -0.8}};
    static final Double[][] Q_B = {
            {-0.4, 0.1, 0.1, 0.2},
            {0.7, -1.2, 0.3, 0.2},
            {0.1, 0.5, -0.9, 0.3},
            {0.2, 0.2, 0.4, -0.8}};

    static final Double[][] Q_C = {
            {-0.5, 0.2, 0.2, 0.1},
            {0.3, -0.9, 0.3, 0.3},
            {0.4, 0.1, -0.6, 0.1},
            {0.1, 0.6, 0.2, -0.9}};

    Value<TimeTree> tree;

    @BeforeEach
    void setUp() {
        // root age 4.0, tips at age 0
        String newick = "((1:2.0, (2:1.0, 3:1.0):1.0):2.0, 4:4.0)";
        NewickParser parser = new NewickParser(new CommonTokenStream(new NewickLexer(CharStreams.fromString(newick))));
        TimeTreeNode root = new NewickASTVisitor().visit(parser.tree());
        TimeTree t = new TimeTree();
        t.setRoot(root);
        tree = new Value<>("tree", t);
    }

    private EpochRateModel epoch(Double[][] q1, Double[][] q2, Double[] ages, Integer[] modelIndex, Double[] rates) {
        return epoch(q1, q2, ages, modelIndex, rates, null);
    }

    private EpochRateModel epoch(Double[][] q1, Double[][] q2, Double[] ages, Integer[] modelIndex, Double[] rates, Double[] relativeRates) {
        return epoch(new Double[][][]{q1, q2}, ages, modelIndex, rates, relativeRates);
    }

    private EpochRateModel epoch(Double[][][] qs, Double[] ages, Integer[] modelIndex, Double[] rates, Double[] relativeRates) {
        return epochRateMatrix(qs, ages, modelIndex, rates, relativeRates).apply().value();
    }

    private static EpochRateMatrix epochRateMatrix(Double[][][] qs, Double[] ages, Integer[] modelIndex, Double[] rates, Double[] relativeRates) {
        return new EpochRateMatrix(new Value<>("Q", qs), new Value<>("epochAges", ages),
                modelIndex == null ? null : new Value<>("modelIndex", modelIndex),
                rates == null ? null : new Value<>("epochRates", rates),
                relativeRates == null ? null : new Value<>("relativeRates", relativeRates));
    }

    /** a PhyloCTMC whose Q is this epoch rate model */
    private PhyloCTMC phyloCTMC(EpochRateModel model) {
        Value<EpochRateModel> q = new Value<>("Q", model);
        return new PhyloCTMC(tree, null, null, q, null, null, new Value<>("L", 50), null);
    }

    private static double[][] P(Double[][] Q, double t) {
        double[][] p = new double[Q.length][Q.length];
        new TransitionProbability(Q, true).getTransitionProbabilities(t, p);
        return p;
    }

    private static double[][] mult(double[][] a, double[][] b) {
        int n = a.length;
        double[][] c = new double[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++)
                for (int k = 0; k < n; k++) c[i][j] += a[i][k] * b[k][j];
        return c;
    }

    private static void assertMatrixEquals(double[][] expected, double[][] actual) {
        for (int i = 0; i < expected.length; i++)
            assertArrayEquals(expected[i], actual[i], TOL, "row " + i);
    }

    @Test
    void branchWithinOneEpochUsesThatEpochsQ() {
        // epoch 0 = [0,1) uses A, epoch 1 = [1,inf) uses B
        EpochRateModel e = epoch(Q_A, Q_B, new Double[]{1.0}, null, null);
        double[][] out = new double[4][4];

        e.getBranchTransitionProbabilities(0.8, 0.2, 1.0, out);
        assertMatrixEquals(P(Q_A, 0.6), out);

        e.getBranchTransitionProbabilities(3.0, 1.5, 1.0, out);
        assertMatrixEquals(P(Q_B, 1.5), out);
    }

    @Test
    void branchAcrossBoundaryIsProductOldToYoung() {
        EpochRateModel e = epoch(Q_A, Q_B, new Double[]{1.0}, null, null);
        double[][] out = new double[4][4];
        double rate = 0.7;

        // parent age 2.5 (epoch B), child age 0.4 (epoch A): B for 1.5, then A for 0.6
        e.getBranchTransitionProbabilities(2.5, 0.4, rate, out);
        assertMatrixEquals(mult(P(Q_B, 1.5 * rate), P(Q_A, 0.6 * rate)), out);
        for (double[] row : out) {
            double s = 0;
            for (double v : row) s += v;
            assertEquals(1.0, s, 1e-9);
        }
    }

    @Test
    void modelIndexAndEpochRatesAcrossManyEpochs() {
        // epochs: [0,1) A, [1,2) B x2, [2,3) A, [3,inf) B x0.5
        EpochRateModel e = epoch(Q_A, Q_B, new Double[]{1.0, 2.0, 3.0},
                new Integer[]{0, 1, 0, 1}, new Double[]{1.0, 2.0, 1.0, 0.5});
        double[][] out = new double[4][4];

        e.getBranchTransitionProbabilities(3.5, 0.5, 1.0, out);
        double[][] expected = mult(mult(mult(P(Q_B, 0.5 * 0.5), P(Q_A, 1.0)), P(Q_B, 2.0)), P(Q_A, 0.5));
        assertMatrixEquals(expected, out);
    }

    @Test
    void sameQInEveryEpochMatchesSingleQ() {
        EpochRateModel e = epoch(Q_A, Q_A, new Double[]{0.5, 1.7}, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(3.0, 0.1, 1.3, out);
        assertMatrixEquals(P(Q_A, 2.9 * 1.3), out);
    }

    @Test
    void boundaryExactlyAtNodeAge() {
        EpochRateModel e = epoch(Q_A, Q_B, new Double[]{1.0}, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(1.0, 0.0, 1.0, out);
        assertMatrixEquals(P(Q_A, 1.0), out);
        e.getBranchTransitionProbabilities(2.0, 1.0, 1.0, out);
        assertMatrixEquals(P(Q_B, 1.0), out);
    }

    @Test
    void sampleSimulatesAlignment() {
        EpochRateModel e = epoch(Q_A, Q_B, new Double[]{1.0, 3.0},
                new Integer[]{0, 1, 0}, null);
        Alignment a = phyloCTMC(e).sample().value();
        assertEquals(4, a.ntaxa());
        assertEquals(50, a.nchar());
    }

    @Test
    void defaultModelIndexAlternatesStartingWithQ1() {
        // epochs: [0,1) Q1, [1,2) Q2, [2,inf) Q1
        EpochRateModel e = epoch(Q_A, Q_B, new Double[]{1.0, 2.0}, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(2.5, 0.5, 1.0, out);
        assertMatrixEquals(mult(mult(P(Q_A, 0.5), P(Q_B, 1.0)), P(Q_A, 0.5)), out);
    }

    @Test
    void relativeRatesScaleEveryQ2Epoch() {
        // epochs: [0,1) A, [1,2) B, [2,3) A, [3,inf) B; relativeRates 0.6 = epochRates 1, 0.6, 1, 0.6
        Double[] ages = {1.0, 2.0, 3.0};
        EpochRateModel rel = epoch(Q_A, Q_B, ages, null, null, new Double[]{0.6});
        EpochRateModel per = epoch(Q_A, Q_B, ages, null, new Double[]{1.0, 0.6, 1.0, 0.6});
        double[][] a = new double[4][4], b = new double[4][4];
        rel.getBranchTransitionProbabilities(3.5, 0.5, 1.3, a);
        per.getBranchTransitionProbabilities(3.5, 0.5, 1.3, b);
        assertMatrixEquals(b, a);
        double[][] expected = mult(mult(mult(P(Q_B, 0.5 * 1.3 * 0.6), P(Q_A, 1.3)), P(Q_B, 1.3 * 0.6)), P(Q_A, 0.5 * 1.3));
        assertMatrixEquals(expected, a);
    }

    @Test
    void relativeRatesMultiplyEpochRates() {
        // epochs: [0,1) A x2, [1,inf) B x0.5, relativeRates 0.4 -> B x0.2
        EpochRateModel e = epoch(Q_A, Q_B, new Double[]{1.0}, null, new Double[]{2.0, 0.5}, new Double[]{0.4});
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(2.0, 0.0, 1.0, out);
        assertMatrixEquals(mult(P(Q_B, 1.0 * 0.5 * 0.4), P(Q_A, 1.0 * 2.0)), out);
    }

    @Test
    void threeMatricesWithModelIndex() {
        // epochs: [0,1) A, [1,2) C, [2,3) B, [3,inf) C
        EpochRateModel e = epoch(new Double[][][]{Q_A, Q_B, Q_C}, new Double[]{1.0, 2.0, 3.0},
                new Integer[]{0, 2, 1, 2}, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(3.5, 0.5, 1.0, out);
        double[][] expected = mult(mult(mult(P(Q_C, 0.5), P(Q_B, 1.0)), P(Q_C, 1.0)), P(Q_A, 0.5));
        assertMatrixEquals(expected, out);
    }

    @Test
    void threeMatricesDefaultModelIndexCycles() {
        // epochs: [0,1) A, [1,2) B, [2,3) C, [3,inf) A
        EpochRateModel e = epoch(new Double[][][]{Q_A, Q_B, Q_C}, new Double[]{1.0, 2.0, 3.0}, null, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(3.5, 0.5, 1.0, out);
        double[][] expected = mult(mult(mult(P(Q_A, 0.5), P(Q_C, 1.0)), P(Q_B, 1.0)), P(Q_A, 0.5));
        assertMatrixEquals(expected, out);
    }

    @Test
    void threeMatricesRelativeRates() {
        // relativeRates [0.6, 1.5]: B x0.6, C x1.5; epochs: [0,1) A, [1,2) B, [2,inf) C
        EpochRateModel e = epoch(new Double[][][]{Q_A, Q_B, Q_C}, new Double[]{1.0, 2.0}, null, null, new Double[]{0.6, 1.5});
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(2.5, 0.5, 1.0, out);
        double[][] expected = mult(mult(P(Q_C, 0.5 * 1.5), P(Q_B, 0.6)), P(Q_A, 0.5));
        assertMatrixEquals(expected, out);
        // sampling works too
        assertEquals(50, phyloCTMC(e).sample().value().nchar());
    }

    /** the PhyloCTMC simulation must use the epoch transition probabilities on each branch */
    @Test
    void phyloCTMCUsesEpochTransitionProbabilities() {
        // with all epochs using A, the epoch PhyloCTMC simulates exactly as a PhyloCTMC with Q = A, same seed
        // symmetric (reversible) Q, so the plain PhyloCTMC's real eigen system is valid too
        Double[][] Q_SYM = {
                {-0.6, 0.1, 0.3, 0.2},
                {0.1, -0.5, 0.2, 0.2},
                {0.3, 0.2, -0.9, 0.4},
                {0.2, 0.2, 0.4, -0.8}};
        EpochRateModel sameQ = epoch(Q_SYM, Q_SYM, new Double[]{0.5, 1.7}, null, null);
        lphy.core.simulator.RandomUtils.setSeed(123);
        Alignment epochAlignment = phyloCTMC(sameQ).sample().value();
        Value<Double[][]> qA = new Value<>("Q", Q_SYM);
        lphy.core.simulator.RandomUtils.setSeed(123);
        Alignment plain = new PhyloCTMC(tree, null, null, qA, null, null, new Value<>("L", 50), null, null).sample().value();
        for (int t = 0; t < plain.ntaxa(); t++)
            for (int i = 0; i < plain.nchar(); i++)
                assertEquals(plain.getState(t, i), epochAlignment.getState(t, i), "taxon " + t + " site " + i);
    }

    /** a hidden-state matrix (covarion) inside an epoch Q is rejected, not simulated with hidden states written out */
    @Test
    void hiddenStateMatrixInEpochIsRejected() {
        REPL repl = new REPL();
        Exception e = assertThrows(Exception.class, () -> repl.parse("""
                ψ ~ Yule(lambda=1.0, n=10);
                Q_c = binaryCovarion(alpha=0.1, s=1.0, vfreq=[0.5, 0.5], hfreq=[0.5, 0.5]);
                Q_epoch = epochRateMatrix(Q=[Q_c, Q_c], epochAges=[0.5]);
                D ~ PhyloCTMC(L=20, tree=ψ, Q=Q_epoch);
                """));
        Throwable cause = e;
        while (cause.getCause() != null && !(cause instanceof UnsupportedOperationException)) cause = cause.getCause();
        assertInstanceOf(UnsupportedOperationException.class, cause, e.toString());
    }

    @Test
    void scriptWithArrayOfThreeMatrices() {
        REPL repl = new REPL();
        repl.parse("""
                ψ ~ Yule(lambda=1.0, n=10);
                Q_a = jukesCantor();
                Q_b = hky(kappa=2.0, freq=[0.1, 0.2, 0.3, 0.4]);
                Q_c = hky(kappa=5.0, freq=[0.25, 0.25, 0.25, 0.25]);
                Qs = [Q_a, Q_b, Q_c];
                Q_epoch = epochRateMatrix(Q=Qs, epochAges=[0.2, 0.5], relativeRates=[0.5, 2.0]);
                D ~ PhyloCTMC(L=20, tree=ψ, Q=Q_epoch);
                """);
        Value<?> qs = repl.getModelDictionary().get("Qs");
        assertInstanceOf(Double[][][].class, qs.value());
        assertInstanceOf(DoubleArray3D.class, qs.getGenerator());
        assertEquals(3, ((Double[][][]) qs.value()).length);
        assertInstanceOf(EpochRateModel.class, repl.getModelDictionary().get("Q_epoch").value());
        Value<?> d = repl.getModelDictionary().get("D");
        assertInstanceOf(PhyloCTMC.class, d.getGenerator());
        assertNotNull(((PhyloCTMC) d.getGenerator()).getEpochQValue());
        Alignment a = (Alignment) d.value();
        assertEquals(10, a.ntaxa());
        assertEquals(20, a.nchar());
    }

    /** an array of matrices given to PhyloCTMC directly still vectorizes: one alignment per matrix */
    @Test
    void arrayOfMatricesToPhyloCTMCStillVectorizes() {
        REPL repl = new REPL();
        repl.parse("""
                ψ ~ Yule(lambda=1.0, n=10);
                D ~ PhyloCTMC(L=20, tree=ψ, Q=[jukesCantor(), hky(kappa=2.0, freq=[0.1, 0.2, 0.3, 0.4])]);
                """);
        Object d = repl.getModelDictionary().get("D").value();
        assertInstanceOf(Alignment[].class, d);
        assertEquals(2, ((Alignment[]) d).length);
    }

    @Test
    void invalidInputsAreRejected() {
        // 3 matrices: relativeRates needs 2 entries, modelIndex must be < 3
        assertThrows(IllegalArgumentException.class,
                () -> epoch(new Double[][][]{Q_A, Q_B, Q_C}, new Double[]{1.0}, null, null, new Double[]{0.5}));
        assertThrows(IllegalArgumentException.class,
                () -> epoch(new Double[][][]{Q_A, Q_B, Q_C}, new Double[]{1.0}, new Integer[]{0, 3}, null, null));
        // matrices of different dimensions
        assertThrows(IllegalArgumentException.class,
                () -> epoch(new Double[][][]{Q_A, {{-1.0, 1.0}, {1.0, -1.0}}}, new Double[]{1.0}, null, null, null));
        // 2 matrices: relativeRates has exactly one positive value
        assertThrows(IllegalArgumentException.class,
                () -> epoch(Q_A, Q_B, new Double[]{1.0}, null, null, new Double[]{0.5, 0.5}));
        assertThrows(IllegalArgumentException.class,
                () -> epoch(Q_A, Q_B, new Double[]{1.0}, null, null, new Double[]{0.0}));
        // modelIndex must be 0 or 1
        assertThrows(IllegalArgumentException.class,
                () -> epoch(Q_A, Q_B, new Double[]{1.0}, new Integer[]{0, 2}, null));
        // modelIndex must have one entry per epoch
        assertThrows(IllegalArgumentException.class,
                () -> epoch(Q_A, Q_B, new Double[]{1.0, 2.0}, new Integer[]{0, 1}, null));
        // epochAges must increase
        assertThrows(IllegalArgumentException.class,
                () -> epoch(Q_A, Q_B, new Double[]{2.0, 1.0}, null, null));
    }
}
