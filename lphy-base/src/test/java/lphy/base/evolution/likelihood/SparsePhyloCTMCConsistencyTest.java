package lphy.base.evolution.likelihood;

import jebl.evolution.sequences.SequenceType;
import lphy.base.evolution.Taxa;
import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.alignment.SimpleAlignment;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.core.simulator.RandomUtils;
import org.apache.commons.math3.distribution.ChiSquaredDistribution;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that {@link PhyloCTMC} and {@link SparsePhyloCTMC} both simulate the alignments the model describes.
 * <p>
 * The two simulators use random numbers differently, so the same seed gives them different alignments.
 * What must agree is the distribution, so each test compares the simulated alignment with the exact answer:
 * <ul>
 *   <li>A site pattern is the column of states at one site, e.g. "A A C T" for four taxa.</li>
 *   <li>The test computes the exact probability of every pattern itself, without using either simulator:
 *       P(t) = e^{Qt} by a Taylor series, and pattern probabilities by Felsenstein's pruning.</li>
 *   <li>It counts how often each pattern occurs in the alignment, and compares the counts with the exact
 *       probabilities using a chi-square goodness-of-fit test. A correct simulator fails a check by chance
 *       with probability {@link #ALPHA}.</li>
 * </ul>
 * Sites with different site rates or root states have different pattern probabilities, so they are checked
 * in separate blocks.
 */
class SparsePhyloCTMCConsistencyTest {

    // the chance that a correct simulator fails one check by bad luck
    private static final double ALPHA = 1e-4;

    // ---------------------------------------------------------------- simulation settings

    /** The simplest case: Jukes-Cantor on a tree whose tips all have the same age. */
    @Test
    void jukesCantor() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;", "jukesCantor()", 4, 100_000);
        s.check();
    }

    /**
     * The settings that scale branch lengths: a clock rate of 0.7 and a different rate on each branch,
     * on a tree with tips of different ages. HKY with unequal base frequencies, so states leave at
     * different rates.
     */
    @Test
    void hkyBranchRatesTipDates() {
        Scenario s = new Scenario("(((A:0.2,B:0.5):0.3,C:0.6):0.2,(D:0.4,E:0.1):0.7):0.0;",
                "hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])", 4, 200_000);
        s.clockRate = 0.7;
        s.branchRates = i -> 0.5 + 0.25 * (i % 5); // 0.5 to 1.5, varies between branches
        s.check();
    }

    /**
     * No root frequencies given, so both simulators must work out the equilibrium of Q themselves.
     * The branches range from very short (0.01) to long (2.0).
     */
    @Test
    void gtrDefaultRootFreqs() {
        Scenario s = new Scenario("((A:0.01,B:0.01):1.5,(C:0.05,D:2.0):0.2):0.0;",
                "gtr(rates=[1.0, 3.0, 0.5, 0.8, 4.0, 1.0], freq=[0.35, 0.15, 0.2, 0.3])", 4, 100_000);
        s.check();
    }

    /**
     * A rate for each site, in three blocks: 0 (the site never changes, so all tips equal the root),
     * 0.2 (slow) and 3.0 (fast). Each block is checked separately.
     */
    @Test
    void siteRates() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "hky(kappa=2.0, freq=[0.3, 0.2, 0.2, 0.3])", 4, 150_000);
        s.siteRates = site -> site < 50_000 ? 0.0 : site < 100_000 ? 0.2 : 3.0;
        s.check();
    }

    /**
     * A root sequence given by the user instead of sampled: the first half all A, the second half all T.
     * Each half is checked against the probabilities for that root state.
     */
    @Test
    void rootSequence() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])", 4, 100_000);
        s.rootStates = site -> site < 50_000 ? 0 : 3;
        s.check();
    }

    /** A data type other than nucleotides: 3 states (the standard data type), on a 6-taxon tree. */
    @Test
    void threeStates() {
        Scenario s = new Scenario("(((A:0.2,B:0.2):0.3,(C:0.4,D:0.4):0.1):0.5,(E:0.6,F:0.6):0.4):0.0;",
                "generalTimeReversible(rates=[1.0, 2.0, 3.0], freq=[0.2, 0.3, 0.5])", 3, 150_000);
        s.dataType = "standard(numStates=3)";
        s.check();
    }

    /**
     * A sampled ancestor: SA is a named internal node with one child, so its sequence is written to the
     * alignment as a fifth row, next to the four tips.
     */
    @Test
    void sampledAncestor() {
        Scenario s = new Scenario("((A:0.3,(B:0.2)SA:0.1):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])", 4, 150_000);
        s.expectedRows = 5;
        s.check();
    }

    /**
     * A non-reversible Q, given as a plain matrix: states move round the cycle A -> C -> G -> T -> A.
     * Its eigenvalues are complex, and PhyloCTMC used to drop their imaginary parts, giving wrong
     * transition probabilities (#602).
     */
    @Test
    void nonReversibleQ() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "[[-1.0, 1.0, 0.0, 0.0], [0.0, -1.0, 1.0, 0.0], [0.0, 0.0, -1.0, 1.0], [1.0, 0.0, 0.0, -1.0]]", 4, 100_000);
        s.check();
    }

    // ---------------------------------------------------------------- reversible models

    private static final String NUC_FREQ = "freq=[0.1, 0.2, 0.3, 0.4]";
    private static final String TREE_3 = "((A:0.2,B:0.3):0.1,C:0.4):0.0;";
    private static final String TREE_4 = "((A:0.3,B:0.2):0.25,(C:0.1,D:0.4):0.3):0.0;";
    private static final String TREE_5 = "(((A:0.2,B:0.5):0.3,C:0.6):0.2,(D:0.4,E:0.1):0.7):0.0;";

    /** name, Q expression, number of states, data type expression, tree, number of sites */
    static Stream<Arguments> reversibleModels() {
        return Stream.of(
                Arguments.of("jukesCantor", "jukesCantor()", 4, "nucleotides()", TREE_4, 100_000),
                Arguments.of("k80", "k80(kappa=3.0)", 4, "nucleotides()", TREE_4, 100_000),
                Arguments.of("f81", "f81(" + NUC_FREQ + ")", 4, "nucleotides()", TREE_4, 100_000),
                Arguments.of("hky", "hky(kappa=4.0, " + NUC_FREQ + ")", 4, "nucleotides()", TREE_4, 100_000),
                Arguments.of("tn93", "tn93(kappa1=2.0, kappa2=6.0, " + NUC_FREQ + ")", 4, "nucleotides()", TREE_4, 100_000),
                Arguments.of("gtr", "gtr(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], " + NUC_FREQ + ")", 4, "nucleotides()", TREE_4, 100_000),
                Arguments.of("generalTimeReversible, 4 states",
                        "generalTimeReversible(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], " + NUC_FREQ + ")", 4, "nucleotides()", TREE_4, 100_000),
                Arguments.of("wag", "wag()", 20, "aminoAcids()", TREE_3, 200_000),
                Arguments.of("lg", "lg()", 20, "aminoAcids()", TREE_3, 200_000),
                Arguments.of("lewisMK, 2 states", "lewisMK(numStates=2)", 2, "binaryDataType()", TREE_5, 100_000),
                Arguments.of("generalTimeReversible, 2 states",
                        "generalTimeReversible(rates=[1.0], freq=[0.3, 0.7])", 2, "binaryDataType()", TREE_5, 100_000),
                Arguments.of("lewisMK, 5 states", "lewisMK(numStates=5)", 5, "standard(numStates=5)", TREE_4, 150_000));
    }

    /**
     * Every built-in reversible model, built by its own LPhy function, simulated by both classes.
     * Amino acid models run in PhyloCTMC only, because SparsePhyloCTMC can't simulate amino acids yet
     * (see {@link #sparseRejectsAminoAcids()}).
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("reversibleModels")
    void reversibleModel(String name, String q, int nStates, String dataType, String newick, int L) {
        Scenario s = new Scenario(newick, q, nStates, L);
        s.dataType = dataType;
        s.withSparse = !dataType.equals("aminoAcids()");
        s.check();
    }

    /**
     * Records a known limitation: SparsePhyloCTMC can't simulate amino acids, because it stores its changes
     * in a VariantStyleAlignment, which rejects them (#538). Once that is supported, remove this test and
     * run the amino acid models in {@link #reversibleModel} with both classes.
     */
    @Test
    void sparseRejectsAminoAcids() {
        REPL repl = new REPL();
        repl.parse("psi = newick(tree=\"" + TREE_3 + "\");\nQ = wag();\ndt = aminoAcids();");
        @SuppressWarnings("unchecked")
        SparsePhyloCTMC sparse = new SparsePhyloCTMC((Value<TimeTree>) lookup(repl, "psi"), null, null,
                (Value<Double[][]>) lookup(repl, "Q"), null, null, new Value<>("L", 10),
                (Value<SequenceType>) lookup(repl, "dt"), null);
        assertThrows(IllegalArgumentException.class, sparse::sample);
    }

    // TREE_4 is rooted on the middle branch, between the A-B and C-D cherries;
    // this is the same tree, with the same branch lengths, rooted on the branch to A instead.
    private static final String TREE_4_REROOTED = "(A:0.1,(B:0.2,(C:0.1,D:0.4):0.55):0.2):0.0;";

    /**
     * With a reversible Q, where the root is placed doesn't change what the tips look like.
     * Both classes simulate on one rooting, and are compared with the exact probabilities on the other.
     */
    @Test
    void reversibleQIgnoresRootPosition() {
        Scenario s = new Scenario(TREE_4, "gtr(rates=[1.0, 3.0, 0.5, 0.8, 4.0, 1.0], freq=[0.35, 0.15, 0.2, 0.3])", 4, 100_000);
        s.truthNewick = TREE_4_REROOTED;
        s.check();
    }

    /**
     * The control for the test above: with a non-reversible Q, the root position does matter. Both classes
     * must then fail the comparison with the other rooting, which shows that the test above can detect a
     * difference.
     */
    @Test
    void nonReversibleQDependsOnRootPosition() {
        Scenario s = new Scenario(TREE_4,
                "[[-1.0, 1.0, 0.0, 0.0], [0.0, -1.0, 1.0, 0.0], [0.0, 0.0, -1.0, 1.0], [1.0, 0.0, 0.0, -1.0]]", 4, 100_000);
        s.truthNewick = TREE_4_REROOTED;
        List<String> failures = s.failures();
        assertEquals(2, failures.size(), "both simulators should differ from the other rooting:\n" + String.join("\n", failures));
    }

    /**
     * PhyloCTMC's transition probabilities for every reversible model, checked directly, with no random
     * numbers: for branch lengths from 0.001 to 10, P(t) equals e^{Qt}, each row sums to 1, and detailed
     * balance holds (pi_i P_ij = pi_j P_ji), which every reversible model must satisfy.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("reversibleModels")
    void transitionProbabilitiesAreExact(String name, String q, int nStates, String dataType, String newick, int L) {
        REPL repl = new REPL();
        repl.parse("psi = newick(tree=\"" + newick + "\");\nQ = " + q + ";");
        @SuppressWarnings("unchecked")
        Value<TimeTree> tree = (Value<TimeTree>) lookup(repl, "psi");
        @SuppressWarnings("unchecked")
        Value<Double[][]> Q = (Value<Double[][]>) lookup(repl, "Q");
        PhyloCTMC ctmc = new PhyloCTMC(tree, null, null, Q, null, null, new Value<>("L", 1), null, null);
        ctmc.setup();

        double[] pi = stationary(Q.value());
        for (double t : new double[]{0.001, 0.1, 0.5, 2.0, 10.0}) {
            double[][] P = new double[nStates][nStates];
            ctmc.getTransitionProbabilities(t, P);
            double[][] exact = expm(Q.value(), t);
            for (int i = 0; i < nStates; i++) {
                double rowSum = 0;
                for (int j = 0; j < nStates; j++) {
                    assertEquals(exact[i][j], P[i][j], 1e-9, name + ": P(" + t + ")[" + i + "][" + j + "]");
                    assertEquals(pi[i] * P[i][j], pi[j] * P[j][i], 1e-9,
                            name + ": detailed balance, t = " + t + ", states " + i + " and " + j);
                    rowSum += P[i][j];
                }
                assertEquals(1.0, rowSum, 1e-9, name + ": row " + i + " of P(" + t + ")");
            }
        }
    }

    // ---------------------------------------------------------------- the scenario and its check

    // Settings for one simulation, and the check that compares both simulators with the exact probabilities.

    interface SiteValue { double at(int i); }
    interface SiteState { int at(int site); }

    static final class Scenario {
        final String newick, q;
        final int nStates, L;
        double clockRate = 1.0;
        SiteValue branchRates;   // by node index, null for all 1
        SiteValue siteRates;     // by site, null for all 1
        SiteState rootStates;    // by site, null to sample the root from the root frequencies
        String dataType = "nucleotides()";
        int expectedRows = -1;   // number of alignment rows, -1 to skip the check
        String truthNewick;      // compute the exact probabilities on this tree instead, null for the same tree
        boolean withSparse = true; // false to check PhyloCTMC only

        Scenario(String newick, String q, int nStates, int L) {
            this.newick = newick;
            this.q = q;
            this.nStates = nStates;
            this.L = L;
        }

        void check() {
            List<String> failures = failures();
            assertTrue(failures.isEmpty(), "pattern counts don't match the model:\n" + String.join("\n", failures));
        }

        /** Simulates with both classes; returns a line for each block whose counts don't match the model. */
        List<String> failures() {
            List<String> failures = new ArrayList<>();
            for (boolean sparse : withSparse ? new boolean[]{false, true} : new boolean[]{false}) {
                RandomUtils.setSeed(sparse ? 2 : 1);
                REPL repl = new REPL();
                repl.parse("psi = newick(tree=\"" + newick + "\");\nQ = " + q + ";\ndt = " + dataType + ";");
                if (truthNewick != null) {
                    if (branchRates != null) throw new IllegalArgumentException("branch rates are indexed by the simulated tree");
                    repl.parse("truth = newick(tree=\"" + truthNewick + "\");");
                }
                @SuppressWarnings("unchecked")
                Value<TimeTree> tree = (Value<TimeTree>) lookup(repl, "psi");
                @SuppressWarnings("unchecked")
                Value<Double[][]> Q = (Value<Double[][]>) lookup(repl, "Q");
                @SuppressWarnings("unchecked")
                Value<SequenceType> dt = (Value<SequenceType>) lookup(repl, "dt");

                int nNodes = tree.value().getNodeCount();
                Value<Double[]> br = null;
                if (branchRates != null) {
                    Double[] r = new Double[nNodes];
                    for (int i = 0; i < nNodes; i++) r[i] = branchRates.at(i);
                    br = new Value<>("branchRates", r);
                }
                Value<Double[]> sr = null;
                if (siteRates != null) {
                    Double[] r = new Double[L];
                    for (int i = 0; i < L; i++) r[i] = siteRates.at(i);
                    sr = new Value<>("siteRates", r);
                }
                Value<Alignment> root = null;
                if (rootStates != null) {
                    Alignment a = new SimpleAlignment(Taxa.createTaxa(1), L, dt.value());
                    for (int i = 0; i < L; i++) a.setState(0, i, rootStates.at(i));
                    root = new Value<>("root", a);
                }
                Value<Number> mu = new Value<>("mu", clockRate);
                Value<Integer> len = new Value<>("L", L);

                PhyloCTMC sim = sparse
                        ? new SparsePhyloCTMC(tree, mu, null, Q, sr, br, len, dt, root)
                        : new PhyloCTMC(tree, mu, null, Q, sr, br, len, dt, root);
                Alignment a = sim.sample().value();
                String name = sparse ? "SparsePhyloCTMC" : "PhyloCTMC";
                if (expectedRows >= 0)
                    assertTrue(a.ntaxa() == expectedRows, name + ": " + a.ntaxa() + " rows, expected " + expectedRows);

                double[] pi = stationary(Q.value());
                @SuppressWarnings("unchecked")
                TimeTree truthTree = truthNewick == null ? tree.value() : ((Value<TimeTree>) lookup(repl, "truth")).value();
                Map<String, Integer> rowOf = new HashMap<>();
                for (String taxon : a.getTaxaNames()) rowOf.put(taxon, a.indexOfTaxon(taxon));
                // blocks of iid sites: same site rate and same root state
                Map<String, List<Integer>> blocks = new LinkedHashMap<>();
                for (int i = 0; i < L; i++) {
                    String key = (siteRates == null ? 1.0 : siteRates.at(i)) + "|" + (rootStates == null ? -1 : rootStates.at(i));
                    blocks.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
                }
                for (var b : blocks.entrySet()) {
                    int first = b.getValue().get(0);
                    double rate = siteRates == null ? 1.0 : siteRates.at(first);
                    double[] rootDist = pi;
                    if (rootStates != null) {
                        rootDist = new double[nStates];
                        rootDist[rootStates.at(first)] = 1.0;
                    }
                    double[] expected = patternProbabilities(truthTree, Q.value(), rootDist, rate * clockRate,
                            branchRates, rowOf, a.ntaxa(), nStates);
                    double[] counts = new double[expected.length];
                    for (int site : b.getValue()) {
                        int code = 0;
                        for (int row = a.ntaxa() - 1; row >= 0; row--) {
                            int st = a.getState(row, site);
                            assertTrue(st >= 0 && st < nStates, name + ": state " + st + " at row " + row + ", site " + site);
                            code = code * nStates + st;
                        }
                        counts[code]++;
                    }
                    double[] chi = chiSquare(counts, expected, b.getValue().size());
                    String line = String.format("%s, block %s (%d sites): chi2 = %.1f, df = %d, p = %.3g",
                            name, b.getKey(), b.getValue().size(), chi[0], (int) chi[1], chi[2]);
                    System.out.println(line);
                    if (chi[2] < ALPHA) failures.add(line);
                }
            }
            return failures;
        }
    }

    static Value<?> lookup(REPL repl, String id) {
        Value<?> v = repl.getModelDictionary().get(id);
        return v != null ? v : repl.getDataDictionary().get(id);
    }

    // ---------------------------------------------------------------- exact pattern probabilities

    /**
     * Probability of every site pattern; pattern code = sum over rows of state(row) * nStates^row,
     * rows being the alignment rows, found by the name of each observed node.
     */
    static double[] patternProbabilities(TimeTree tree, Double[][] Q, double[] rootDist, double rateScale,
                                         SiteValue branchRates, Map<String, Integer> rowOf, int nRows, int nStates) {
        // P(t) for the branch above each node, computed once
        Map<TimeTreeNode, double[][]> P = new HashMap<>();
        for (TimeTreeNode node : tree.getNodes()) {
            if (node.isRoot()) continue;
            double t = rateScale * (node.getParent().getAge() - node.getAge());
            if (branchRates != null) t *= branchRates.at(node.getIndex());
            P.put(node, expm(Q, t));
        }
        int nPatterns = (int) Math.pow(nStates, nRows);
        double[] p = new double[nPatterns];
        int[] pattern = new int[nRows];
        for (int code = 0; code < nPatterns; code++) {
            int c = code;
            for (int row = 0; row < nRows; row++) { pattern[row] = c % nStates; c /= nStates; }
            double[] partial = prune(tree.getRoot(), P, rowOf, pattern, nStates);
            double sum = 0;
            for (int s = 0; s < nStates; s++) sum += rootDist[s] * partial[s];
            p[code] = sum;
        }
        return p;
    }

    // partial[s] = P(observed states below node | node in state s)
    static double[] prune(TimeTreeNode node, Map<TimeTreeNode, double[][]> P, Map<String, Integer> rowOf,
                          int[] pattern, int nStates) {
        double[] partial = new double[nStates];
        Arrays.fill(partial, 1.0);
        boolean observed = node.isLeaf() || (node.isSingleChildNonOrigin() && node.getId() != null);
        if (observed) {
            int st = pattern[Objects.requireNonNull(rowOf.get(node.getId()), "no row for " + node.getId())];
            for (int s = 0; s < nStates; s++) partial[s] = (s == st) ? 1.0 : 0.0;
        }
        for (TimeTreeNode child : node.getChildren()) {
            double[][] Pc = P.get(child);
            double[] cp = prune(child, P, rowOf, pattern, nStates);
            for (int s = 0; s < nStates; s++) {
                double v = 0;
                for (int j = 0; j < nStates; j++) v += Pc[s][j] * cp[j];
                partial[s] *= v;
            }
        }
        return partial;
    }

    /** e^{Qt} by a Taylor series with scaling and squaring, independent of the simulators' eigen code. */
    static double[][] expm(Double[][] Q, double t) {
        int n = Q.length;
        double norm = 0;
        for (Double[] row : Q) { double r = 0; for (Double v : row) r += Math.abs(v); norm = Math.max(norm, r); }
        int squarings = Math.max(0, (int) Math.ceil(Math.log(norm * Math.abs(t) + 1e-300) / Math.log(2)) + 4);
        double scale = t / Math.pow(2, squarings);
        double[][] A = new double[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) A[i][j] = Q[i][j] * scale;
        double[][] result = identity(n), term = identity(n);
        for (int k = 1; k <= 20; k++) {
            term = multiply(term, A);
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) { term[i][j] /= k; result[i][j] += term[i][j]; }
        }
        for (int s = 0; s < squarings; s++) result = multiply(result, result);
        return result;
    }

    static double[][] identity(int n) {
        double[][] m = new double[n][n];
        for (int i = 0; i < n; i++) m[i][i] = 1.0;
        return m;
    }

    static double[][] multiply(double[][] a, double[][] b) {
        int n = a.length;
        double[][] c = new double[n][n];
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) for (int j = 0; j < n; j++) c[i][j] += a[i][k] * b[k][j];
        return c;
    }

    /** Solves pi Q = 0 with sum(pi) = 1 by Gaussian elimination with partial pivoting. */
    static double[] stationary(Double[][] q) {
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
                double f = a[r][col] / a[col][col];
                for (int c = col; c <= n; c++) a[r][c] -= f * a[col][c];
            }
        }
        double[] pi = new double[n];
        for (int i = 0; i < n; i++) pi[i] = a[i][n] / a[i][i];
        return pi;
    }

    /** Pearson chi-square, pooling cells with an expected count below 5: {statistic, df, p-value}. */
    static double[] chiSquare(double[] counts, double[] probs, int nSites) {
        double stat = 0, pooledObs = 0, pooledExp = 0;
        int cells = 0;
        for (int i = 0; i < counts.length; i++) {
            double e = probs[i] * nSites;
            if (e < 5) {
                pooledObs += counts[i];
                pooledExp += e;
                if (e == 0 && counts[i] > 0) return new double[]{Double.POSITIVE_INFINITY, 1, 0.0}; // impossible pattern
            } else {
                stat += (counts[i] - e) * (counts[i] - e) / e;
                cells++;
            }
        }
        if (pooledExp > 0) {
            stat += (pooledObs - pooledExp) * (pooledObs - pooledExp) / pooledExp;
            cells++;
        }
        int df = Math.max(1, cells - 1);
        double p = 1 - new ChiSquaredDistribution(null, df).cumulativeProbability(stat);
        return new double[]{stat, df, p};
    }
}
