package lphy.base.evolution.likelihood;

import jebl.evolution.sequences.SequenceType;
import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.coalescent.Coalescent;
import lphy.base.evolution.datatype.Binary;
import lphy.base.evolution.datatype.Continuous;
import lphy.base.evolution.datatype.Standard;
import lphy.base.evolution.substitutionmodel.JukesCantor;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.spi.SequenceTypeBaseImpl;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.core.simulator.RandomUtils;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.*;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Simulates an alignment with {@link PhyloCTMC} for every substitution model in lphy-base, each with the
 * data type it is meant for, and checks that the alignment is what the model describes:
 * <ol>
 *   <li>it has the expected data type;</li>
 *   <li>every cell is one of the states the model emits: no gap, unknown or ambiguity code leaks in;</li>
 *   <li>every one of those states occurs, so no states have been folded together;</li>
 *   <li>the state frequencies at the tips match the stationary distribution of Q, within 4 standard errors.</li>
 * </ol>
 * Check 4 is what catches a wrong mapping from Q's states to the alignment's states: a mapping that
 * still gives valid states would pass 2 and 3, but changes the frequencies.
 * <p>
 * {@link #everyDataTypeIsCovered()} fails when lphy-base registers a data type that no case uses.
 */
class PhyloCTMCDataTypeTest {

    private static final int SEED = 777;
    private static final int TAXA = 16;
    private static final int SITES = 2000;
    // How many standard errors a state's frequency at the tips may differ from Q's stationary distribution:
    // a z-score margin, the same for every data type. It is not the number of states (4 for nucleotides);
    // the number of states already tightens the tolerance through p, as more states give smaller frequencies.
    // Sites are independent but the tips at one site are not, so the standard error of a tip frequency p is
    // at most sqrt(p(1-p)/SITES): about 0.04 allowed for nucleotides, 0.01 to 0.03 for amino acids.
    // The largest deviation with SEED is 2.27 standard errors, so 4 leaves room without depending on the seed.
    private static final double FREQ_STANDARD_ERRORS = 4;

    private static final String NUC = "nucleotides()";
    private static final String AA = "aminoAcids()";
    private static final String BIN = "binaryDataType()";
    private static final String NUC_FREQ = "freq=[0.1, 0.2, 0.3, 0.4]";

    /**
     * @param name          the label shown in the test report
     * @param q             the LPhy expression for Q
     * @param dataType      the LPhy expression for the dataType argument, or null to leave it out
     * @param expectedType  the name of the data type the alignment must have
     * @param visible       the number of states the model emits: Q's size, or for a hidden-state model the
     *                      number of visible states. Can be less than the data type's canonical state count:
     *                      jebl's amino acids have 22 (with U and O), but the models have 20.
     * @param visibleState  maps a state of Q to the state it is written as in the alignment
     */
    record Case(String name, String q, String dataType, String expectedType, int visible,
                IntUnaryOperator visibleState) {
        Case(String name, String q, String dataType, String expectedType, int visible) {
            this(name, q, dataType, expectedType, visible, IntUnaryOperator.identity());
        }

        String script() {
            return "psi ~ Coalescent(theta=1.0, n=" + TAXA + ");\n" +
                    "Q = " + q + ";\n" +
                    "D ~ PhyloCTMC(tree=psi, Q=Q, L=" + SITES +
                    (dataType == null ? "" : ", dataType=" + dataType) + ");";
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Case> matchedCases() {
        String nucleotide = SequenceType.NUCLEOTIDE.getName();
        String aminoAcid = SequenceType.AMINO_ACID.getName();
        String binary = Binary.getInstance().getName();
        String standard = Standard.NAME;
        List<Case> cases = new ArrayList<>(List.of(
                // nucleotide: every nucleotide model, with the data type given and left out (the default)
                new Case("jukesCantor", "jukesCantor()", NUC, nucleotide, 4),
                new Case("jukesCantor, default dataType", "jukesCantor()", null, nucleotide, 4),
                new Case("k80", "k80(kappa=4.0)", NUC, nucleotide, 4),
                new Case("f81", "f81(" + NUC_FREQ + ")", NUC, nucleotide, 4),
                new Case("hky", "hky(kappa=4.0, " + NUC_FREQ + ")", NUC, nucleotide, 4),
                new Case("hky, default dataType", "hky(kappa=4.0, " + NUC_FREQ + ")", null, nucleotide, 4),
                new Case("tn93", "tn93(kappa1=2.0, kappa2=6.0, " + NUC_FREQ + ")", NUC, nucleotide, 4),
                new Case("gtr", "gtr(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], " + NUC_FREQ + ")", NUC, nucleotide, 4),
                new Case("generalTimeReversible, 4 states",
                        "generalTimeReversible(rates=[1.0, 2.0, 1.0, 1.0, 2.0, 1.0], " + NUC_FREQ + ")",
                        NUC, nucleotide, 4),
                // amino acids: Obama with its first model (WAG)
                new Case("obama", "obama(modelIndicator=0)", AA, aminoAcid, 20),
                // binary
                new Case("lewisMK, 2 states", "lewisMK(numStates=2)", BIN, binary, 2),
                new Case("generalTimeReversible, 2 states",
                        "generalTimeReversible(rates=[1.0], freq=[0.3, 0.7])", BIN, binary, 2),
                // standard
                new Case("lewisMK, 3 states", "lewisMK(numStates=3)", "standard(numStates=3)", standard, 3),
                new Case("lewisMK, 5 states", "lewisMK(numStates=5)", "standard(numStates=5)", standard, 5),
                new Case("generalTimeReversible, 3 states",
                        "generalTimeReversible(rates=[1.0, 2.0, 3.0], freq=[0.2, 0.3, 0.5])",
                        "standard(numStates=3)", standard, 3)
        ));
        // amino acids: every empirical model
        for (String model : List.of("wag", "jtt", "lg", "dayhoff", "dcmut", "cpREV", "mtREV", "mtMam", "mtArt",
                "blosum62", "vt", "rtREV", "flu", "hivb", "hivw"))
            cases.add(new Case(model, model + "()", AA, aminoAcid, 20));
        return cases.stream();
    }

    /** Hidden-state models: Q has more states than the data type, and each maps onto a visible one. */
    static Stream<Case> hiddenStateCases() {
        // states 0 and 1 are the slow 0 and 1, states 2 and 3 the fast 0 and 1.
        // vfreq differs from hfreq, so a mapping that mixes up visible and hidden states changes the frequencies.
        return Stream.of(new Case("binaryCovarion",
                "binaryCovarion(alpha=0.1, s=0.5, vfreq=[0.2, 0.8], hfreq=[0.5, 0.5])",
                BIN, Binary.getInstance().getName(), 2, state -> state % 2));
    }

    /** Q does not match the data type: the simulation should fail instead of writing a wrong alignment. */
    static Stream<Case> mismatchedCases() {
        return Stream.of(
                new Case("wag, default dataType", "wag()", null, null, 0),
                new Case("wag on nucleotides", "wag()", NUC, null, 0),
                new Case("hky on amino acids", "hky(kappa=4.0, " + NUC_FREQ + ")", AA, null, 0),
                new Case("lewisMK 5 states, default dataType", "lewisMK(numStates=5)", null, null, 0),
                new Case("lewisMK 3 states on binary", "lewisMK(numStates=3)", BIN, null, 0),
                new Case("binaryCovarion, default dataType",
                        "binaryCovarion(alpha=0.1, s=0.5, vfreq=[0.2, 0.8], hfreq=[0.5, 0.5])", null, null, 0));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("matchedCases")
    void alignmentMatchesTheModel(Case c) {
        checkAlignment(c);
    }

    @Disabled("hidden states 2 and 3 are written as '?' and '-' until #585 is merged")
    @ParameterizedTest(name = "{0}")
    @MethodSource("hiddenStateCases")
    void hiddenStatesAreWrittenAsVisibleStates(Case c) {
        checkAlignment(c);
    }

    @Disabled("PhyloCTMC does not check Q against the data type yet, see #589")
    @ParameterizedTest(name = "{0}")
    @MethodSource("mismatchedCases")
    void mismatchedQAndDataTypeFails(Case c) {
        assertThrows(RuntimeException.class, () -> simulate(c));
    }

    /** Continuous characters are not simulated by a CTMC (see PhyloBrownian), so PhyloCTMC rejects them. */
    @Test
    void continuousIsRejected() {
        RandomUtils.setSeed(SEED);
        TimeTree tree = new Coalescent(new Value<>(null, 1.0), new Value<>(null, 4), null).sample().value();
        PhyloCTMC ctmc = new PhyloCTMC(new Value<>(null, tree), null, null, new JukesCantor(null).apply(),
                null, null, new Value<>(null, 10), new Value<>(null, Continuous.getInstance()), null);
        assertThrows(RuntimeException.class, ctmc::sample);
    }

    /**
     * Every data type lphy-base registers, plus Standard (made by the standard function, not registered),
     * must be the expected type of at least one case, or be continuous. A new data type fails here
     * until it gets a case.
     */
    @Test
    void everyDataTypeIsCovered() {
        Set<String> covered = Stream.concat(matchedCases(), hiddenStateCases())
                .map(Case::expectedType).collect(Collectors.toSet());
        Set<String> dataTypes = new SequenceTypeBaseImpl().declareSequenceTypes().values().stream()
                .map(SequenceType::getName).collect(Collectors.toCollection(TreeSet::new));
        dataTypes.add(Standard.NAME);
        dataTypes.remove(Continuous.getInstance().getName());   // see continuousIsRejected

        Set<String> missing = new TreeSet<>(dataTypes);
        missing.removeAll(covered);
        assertTrue(missing.isEmpty(), "data types without a PhyloCTMC case: " + missing);
    }

    private static Value<?> simulate(Case c) {
        RandomUtils.setSeed(SEED);
        REPL repl = new REPL();
        repl.parse(c.script());
        return repl.getModelDictionary().get("D");
    }

    private static void checkAlignment(Case c) {
        Value<?> d = simulate(c);
        Alignment alignment = (Alignment) d.value();
        SequenceType type = alignment.getSequenceType();

        // 1. data type
        assertEquals(c.expectedType(), type.getName(), "data type");
        assertTrue(c.visible() <= type.getCanonicalStateCount(), "the model emits " + c.visible() +
                " states, more than the " + type.getCanonicalStateCount() + " canonical states of " + type.getName());
        assertEquals(TAXA, alignment.ntaxa(), "taxa");
        assertEquals(SITES, alignment.nchar(), "sites");

        // 2. every cell is one of the states the model emits
        int[] counts = new int[c.visible()];
        for (int i = 0; i < alignment.ntaxa(); i++) {
            for (int j = 0; j < alignment.nchar(); j++) {
                int state = alignment.getState(i, j);
                assertTrue(state >= 0 && state < c.visible(), "taxon " + i + ", site " + j +
                        ": state " + state + " is not one of the " + c.visible() + " states the model emits");
                counts[state]++;
            }
        }

        // 3. every one of those states occurs
        for (int s = 0; s < counts.length; s++)
            assertTrue(counts[s] > 0, "state " + s + " never occurs");

        // 4. tip frequencies match Q's stationary distribution, mapped onto the visible states
        Double[][] q = ((PhyloCTMC) d.getGenerator()).getQValue().value();
        double[] pi = stationary(q);
        double[] expected = new double[c.visible()];
        for (int s = 0; s < pi.length; s++)
            expected[c.visibleState().applyAsInt(s)] += pi[s];
        double cells = (double) TAXA * SITES;
        for (int s = 0; s < counts.length; s++) {
            double tolerance = FREQ_STANDARD_ERRORS * Math.sqrt(expected[s] * (1 - expected[s]) / SITES);
            assertEquals(expected[s], counts[s] / cells, tolerance, "frequency of state " + s);
        }
    }

    /** Solves pi Q = 0 with sum(pi) = 1 by Gaussian elimination with partial pivoting. */
    static double[] stationary(Double[][] q) {
        int n = q.length;
        double[][] a = new double[n][n + 1];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++)
                a[i][j] = q[j][i];   // the transpose: (pi Q)_i = sum_j pi_j Q_ji
        for (int j = 0; j < n; j++)
            a[n - 1][j] = 1.0;       // replace the last (redundant) equation by sum(pi) = 1
        a[n - 1][n] = 1.0;

        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int r = col + 1; r < n; r++)
                if (Math.abs(a[r][col]) > Math.abs(a[pivot][col])) pivot = r;
            double[] tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp;
            for (int r = 0; r < n; r++) {
                if (r == col) continue;
                double f = a[r][col] / a[col][col];
                for (int k = col; k <= n; k++) a[r][k] -= f * a[col][k];
            }
        }
        double[] pi = new double[n];
        for (int i = 0; i < n; i++) pi[i] = a[i][n] / a[i][i];
        return pi;
    }
}
