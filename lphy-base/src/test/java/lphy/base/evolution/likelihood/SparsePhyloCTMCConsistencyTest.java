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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that {@link SparsePhyloCTMC} and {@link PhyloCTMC} simulate the same distribution of alignments.
 * <p>
 * The two use the random number stream differently, so the same seed gives different alignments.
 * What must agree is the distribution. Each scenario simulates an alignment with both, and compares the
 * counts of every site pattern (the states of all output rows at one site) with the exact pattern
 * probabilities, computed here independently of both simulators: P(t) by a Taylor series with scaling
 * and squaring, and the pattern probabilities by Felsenstein's pruning over the same tree.
 * <p>
 * Within a block of sites with the same site rate (and the same root state, if a root sequence is given),
 * sites are independent and identically distributed, so the pattern counts are multinomial and a Pearson
 * chi-square goodness-of-fit test applies. Cells with an expected count below 5 are pooled.
 */
class SparsePhyloCTMCConsistencyTest {

    // chance that a correct simulator fails one block by chance
    private static final double ALPHA = 1e-4;

    // ---------------------------------------------------------------- scenarios

    // Jukes-Cantor on an ultrametric tree
    @Test
    void jukesCantor() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;", "jukesCantor()", 4, 100_000);
        s.check();
    }

    // HKY with unequal frequencies and exit rates, clock rate != 1, a rate for each branch, tip dates
    @Test
    void hkyBranchRatesTipDates() {
        Scenario s = new Scenario("(((A:0.2,B:0.5):0.3,C:0.6):0.2,(D:0.4,E:0.1):0.7):0.0;",
                "hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])", 4, 200_000);
        s.clockRate = 0.7;
        s.branchRates = i -> 0.5 + 0.25 * (i % 5); // 0.5 to 1.5, varies between branches
        s.check();
    }

    // GTR with root frequencies left out (both then use the equilibrium), very short and long branches
    @Test
    void gtrDefaultRootFreqs() {
        Scenario s = new Scenario("((A:0.01,B:0.01):1.5,(C:0.05,D:2.0):0.2):0.0;",
                "gtr(rates=[1.0, 3.0, 0.5, 0.8, 4.0, 1.0], freq=[0.35, 0.15, 0.2, 0.3])", 4, 100_000);
        s.check();
    }

    // site rates in three blocks: 0 (never changes), 0.2 and 3.0
    @Test
    void siteRates() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "hky(kappa=2.0, freq=[0.3, 0.2, 0.2, 0.3])", 4, 150_000);
        s.siteRates = site -> site < 50_000 ? 0.0 : site < 100_000 ? 0.2 : 3.0;
        s.check();
    }

    // a given root sequence: first half all A, second half all T
    @Test
    void rootSequence() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])", 4, 100_000);
        s.rootStates = site -> site < 50_000 ? 0 : 3;
        s.check();
    }

    // three states (standard data type), on a larger tree
    @Test
    void threeStates() {
        Scenario s = new Scenario("(((A:0.2,B:0.2):0.3,(C:0.4,D:0.4):0.1):0.5,(E:0.6,F:0.6):0.4):0.0;",
                "generalTimeReversible(rates=[1.0, 2.0, 3.0], freq=[0.2, 0.3, 0.5])", 3, 150_000);
        s.dataType = "standard(numStates=3)";
        s.check();
    }

    // a sampled ancestor: SA is a named node with one child, so it is written to the alignment as well
    @Test
    void sampledAncestor() {
        Scenario s = new Scenario("((A:0.3,(B:0.2)SA:0.1):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "hky(kappa=4.0, freq=[0.1, 0.2, 0.3, 0.4])", 4, 150_000);
        s.expectedRows = 5;
        s.check();
    }

    // a non-reversible Q given as a plain matrix: the cycle A -> C -> G -> T -> A has complex eigenvalues,
    // which PhyloCTMC's real eigen path used to drop (#602)
    @Test
    void nonReversibleQ() {
        Scenario s = new Scenario("((A:0.3,B:0.3):0.4,(C:0.1,D:0.1):0.6):0.0;",
                "[[-1.0, 1.0, 0.0, 0.0], [0.0, -1.0, 1.0, 0.0], [0.0, 0.0, -1.0, 1.0], [1.0, 0.0, 0.0, -1.0]]", 4, 100_000);
        s.check();
    }

    // ---------------------------------------------------------------- the scenario and its check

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

        Scenario(String newick, String q, int nStates, int L) {
            this.newick = newick;
            this.q = q;
            this.nStates = nStates;
            this.L = L;
        }

        void check() {
            List<String> failures = new ArrayList<>();
            for (boolean sparse : new boolean[]{false, true}) {
                RandomUtils.setSeed(sparse ? 2 : 1);
                REPL repl = new REPL();
                repl.parse("psi = newick(tree=\"" + newick + "\");\nQ = " + q + ";\ndt = " + dataType + ";");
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
                // blocks of iid sites: same site rate and same root state
                java.util.Map<String, List<Integer>> blocks = new java.util.LinkedHashMap<>();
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
                    double[] expected = patternProbabilities(tree.value(), Q.value(), rootDist, rate * clockRate,
                            branchRates, a.ntaxa(), nStates);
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
            assertTrue(failures.isEmpty(), "pattern counts don't match the model:\n" + String.join("\n", failures));
        }
    }

    static Value<?> lookup(REPL repl, String id) {
        Value<?> v = repl.getModelDictionary().get(id);
        return v != null ? v : repl.getDataDictionary().get(id);
    }

    // ---------------------------------------------------------------- exact pattern probabilities

    /**
     * Probability of every site pattern; pattern code = sum over rows of state(row) * nStates^row,
     * rows being the alignment rows (TimeTreeNode.getLeafIndex(), set by the simulator's setup).
     */
    static double[] patternProbabilities(TimeTree tree, Double[][] Q, double[] rootDist, double rateScale,
                                         SiteValue branchRates, int nRows, int nStates) {
        int nPatterns = (int) Math.pow(nStates, nRows);
        double[] p = new double[nPatterns];
        int[] pattern = new int[nRows];
        for (int code = 0; code < nPatterns; code++) {
            int c = code;
            for (int row = 0; row < nRows; row++) { pattern[row] = c % nStates; c /= nStates; }
            double[] partial = prune(tree.getRoot(), Q, rateScale, branchRates, pattern, nStates);
            double sum = 0;
            for (int s = 0; s < nStates; s++) sum += rootDist[s] * partial[s];
            p[code] = sum;
        }
        return p;
    }

    // partial[s] = P(observed states below node | node in state s)
    static double[] prune(TimeTreeNode node, Double[][] Q, double rateScale, SiteValue branchRates,
                          int[] pattern, int nStates) {
        double[] partial = new double[nStates];
        Arrays.fill(partial, 1.0);
        boolean observed = node.isLeaf() || (node.isSingleChildNonOrigin() && node.getId() != null);
        if (observed) {
            int st = pattern[node.getLeafIndex()];
            for (int s = 0; s < nStates; s++) partial[s] = (s == st) ? 1.0 : 0.0;
        }
        for (TimeTreeNode child : node.getChildren()) {
            double t = rateScale * (node.getAge() - child.getAge());
            if (branchRates != null) t *= branchRates.at(child.getIndex());
            double[][] P = expm(Q, t);
            double[] cp = prune(child, Q, rateScale, branchRates, pattern, nStates);
            for (int s = 0; s < nStates; s++) {
                double v = 0;
                for (int j = 0; j < nStates; j++) v += P[s][j] * cp[j];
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
