package lphy.base.evolution.likelihood;

import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.base.parser.newick.NewickASTVisitor;
import lphy.base.parser.newick.NewickLexer;
import lphy.base.parser.newick.NewickParser;
import lphy.core.model.Value;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class EpochPhyloCTMCTest {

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

    private EpochPhyloCTMC epoch(Double[][] q1, Double[][] q2, Double[] ages, Integer[] modelIndex, Double[] rates) {
        return epoch(q1, q2, ages, modelIndex, rates, null);
    }

    private EpochPhyloCTMC epoch(Double[][] q1, Double[][] q2, Double[] ages, Integer[] modelIndex, Double[] rates, Double[] relativeRates) {
        EpochPhyloCTMC e = new EpochPhyloCTMC(tree, null, null, new Value<>("Q1", q1), new Value<>("Q2", q2),
                new Value<>("epochAges", ages),
                modelIndex == null ? null : new Value<>("modelIndex", modelIndex),
                rates == null ? null : new Value<>("epochRates", rates),
                relativeRates == null ? null : new Value<>("relativeRates", relativeRates),
                null, null, new Value<>("L", 50), null);
        e.setup();
        return e;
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
        EpochPhyloCTMC e = epoch(Q_A, Q_B, new Double[]{1.0}, null, null);
        double[][] out = new double[4][4];

        e.getBranchTransitionProbabilities(0.8, 0.2, 1.0, out);
        assertMatrixEquals(P(Q_A, 0.6), out);

        e.getBranchTransitionProbabilities(3.0, 1.5, 1.0, out);
        assertMatrixEquals(P(Q_B, 1.5), out);
    }

    @Test
    void branchAcrossBoundaryIsProductOldToYoung() {
        EpochPhyloCTMC e = epoch(Q_A, Q_B, new Double[]{1.0}, null, null);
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
        EpochPhyloCTMC e = epoch(Q_A, Q_B, new Double[]{1.0, 2.0, 3.0},
                new Integer[]{0, 1, 0, 1}, new Double[]{1.0, 2.0, 1.0, 0.5});
        double[][] out = new double[4][4];

        e.getBranchTransitionProbabilities(3.5, 0.5, 1.0, out);
        double[][] expected = mult(mult(mult(P(Q_B, 0.5 * 0.5), P(Q_A, 1.0)), P(Q_B, 2.0)), P(Q_A, 0.5));
        assertMatrixEquals(expected, out);
    }

    @Test
    void sameQInEveryEpochMatchesSingleQ() {
        EpochPhyloCTMC e = epoch(Q_A, Q_A, new Double[]{0.5, 1.7}, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(3.0, 0.1, 1.3, out);
        assertMatrixEquals(P(Q_A, 2.9 * 1.3), out);
    }

    @Test
    void boundaryExactlyAtNodeAge() {
        EpochPhyloCTMC e = epoch(Q_A, Q_B, new Double[]{1.0}, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(1.0, 0.0, 1.0, out);
        assertMatrixEquals(P(Q_A, 1.0), out);
        e.getBranchTransitionProbabilities(2.0, 1.0, 1.0, out);
        assertMatrixEquals(P(Q_B, 1.0), out);
    }

    @Test
    void sampleSimulatesAlignment() {
        EpochPhyloCTMC e = epoch(Q_A, Q_B, new Double[]{1.0, 3.0},
                new Integer[]{0, 1, 0}, null);
        Alignment a = e.sample().value();
        assertEquals(4, a.ntaxa());
        assertEquals(50, a.nchar());
    }

    @Test
    void defaultModelIndexAlternatesStartingWithQ1() {
        // epochs: [0,1) Q1, [1,2) Q2, [2,inf) Q1
        EpochPhyloCTMC e = epoch(Q_A, Q_B, new Double[]{1.0, 2.0}, null, null);
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(2.5, 0.5, 1.0, out);
        assertMatrixEquals(mult(mult(P(Q_A, 0.5), P(Q_B, 1.0)), P(Q_A, 0.5)), out);
    }

    @Test
    void relativeRatesScaleEveryQ2Epoch() {
        // epochs: [0,1) A, [1,2) B, [2,3) A, [3,inf) B; relativeRates 0.6 = epochRates 1, 0.6, 1, 0.6
        Double[] ages = {1.0, 2.0, 3.0};
        EpochPhyloCTMC rel = epoch(Q_A, Q_B, ages, null, null, new Double[]{0.6});
        EpochPhyloCTMC per = epoch(Q_A, Q_B, ages, null, new Double[]{1.0, 0.6, 1.0, 0.6});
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
        EpochPhyloCTMC e = epoch(Q_A, Q_B, new Double[]{1.0}, null, new Double[]{2.0, 0.5}, new Double[]{0.4});
        double[][] out = new double[4][4];
        e.getBranchTransitionProbabilities(2.0, 0.0, 1.0, out);
        assertMatrixEquals(mult(P(Q_B, 1.0 * 0.5 * 0.4), P(Q_A, 1.0 * 2.0)), out);
    }

    @Test
    void invalidInputsAreRejected() {
        // relativeRates: exactly one positive value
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
