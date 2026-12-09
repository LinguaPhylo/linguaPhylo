package lphy.base.evolution.substitutionmodel;

import lphy.core.model.Generator;
import lphy.core.model.Value;
import lphy.core.parser.ParserUtils;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks TN93's rate matrix, and that it reduces to HKY and K80 in their special cases.
 * PhyloCTMCDataTypeTest checks the alignments it simulates.
 */
class TN93Test {

    private static final Double[] FREQ = {0.1, 0.2, 0.3, 0.4};
    private static final Double[] EQUAL_FREQ = {0.25, 0.25, 0.25, 0.25};
    private static final double EPS = 1e-12;

    private static Value<Double[][]> tn93(Number kappa1, Number kappa2, Double[] freq, Number meanRate) {
        return new TN93(new Value<>(null, kappa1), new Value<>(null, kappa2), new Value<>(null, freq),
                meanRate == null ? null : new Value<>(null, meanRate)).apply();
    }

    @Test
    void rateMatrixIsValid() {
        Double[][] q = tn93(2.0, 6.0, FREQ, null).value();

        for (int i = 0; i < 4; i++) {
            double rowSum = 0.0;
            for (int j = 0; j < 4; j++) {
                assertTrue(Double.isFinite(q[i][j]), "Q[" + i + "][" + j + "] = " + q[i][j]);
                if (i != j) assertTrue(q[i][j] > 0.0, "Q[" + i + "][" + j + "] = " + q[i][j]);
                rowSum += q[i][j];
            }
            assertEquals(0.0, rowSum, EPS, "row " + i + " must sum to 0");
        }

        // freq is the stationary distribution: (freq Q)_j = 0 for every j
        for (int j = 0; j < 4; j++) {
            double flow = 0.0;
            for (int i = 0; i < 4; i++) flow += FREQ[i] * q[i][j];
            assertEquals(0.0, flow, EPS, "(freq Q)_" + j);
        }

        assertEquals(1.0, totalRate(q, FREQ), EPS, "one expected substitution per unit time");

        // kappa1 scales A<->G (0<->2), kappa2 scales C<->T (1<->3), relative to transversions
        assertEquals(2.0, q[0][2] / FREQ[2] / (q[0][1] / FREQ[1]), EPS);
        assertEquals(6.0, q[1][3] / FREQ[3] / (q[1][0] / FREQ[0]), EPS);
    }

    @Test
    void meanRateScalesTheMatrix() {
        assertEquals(2.5, totalRate(tn93(2.0, 6.0, FREQ, 2.5).value(), FREQ), EPS);
    }

    /** TN93 with kappa1 = kappa2 = kappa is HKY. */
    @Test
    void equalKappasGiveHKY() {
        Double[][] tn93 = tn93(3.0, 3.0, FREQ, null).value();
        Double[][] hky = new HKY(new Value<>(null, 3.0), new Value<>(null, FREQ), null).apply().value();
        assertMatrixEquals(hky, tn93);
    }

    /** TN93 with kappa1 = kappa2 = kappa and equal base frequencies is K80. */
    @Test
    void equalKappasAndFrequenciesGiveK80() {
        Double[][] tn93 = tn93(3.0, 3.0, EQUAL_FREQ, null).value();
        Double[][] k80 = new K80(new Value<>(null, 3.0), null).apply().value();
        assertMatrixEquals(k80, tn93);
    }

    /** Like hky's kappa, the kappas take any Number, so a script can write kappa1=2. */
    @Test
    void integerKappasMatch() {
        Map<String, Value> arguments = new LinkedHashMap<>();
        arguments.put(TN93.kappa1ParamName, new Value<>(null, 2));
        arguments.put(TN93.kappa2ParamName, new Value<>(null, 6));
        arguments.put(SubstModelParamNames.FreqParamName, new Value<>(null, FREQ));
        List<Generator> matches = ParserUtils.getMatchingFunctions("tn93", arguments);
        assertEquals(1, matches.size(), "matches: " + matches);
        assertInstanceOf(TN93.class, matches.getFirst());

        Value<Double[][]> q = ((TN93) matches.getFirst()).apply();
        assertMatrixEquals(tn93(2.0, 6.0, FREQ, null).value(), q.value());
    }

    /** Q is an anonymous value, like every other rate matrix, so it gets no made-up id. */
    @Test
    void rateMatrixHasNoId() {
        assertNull(tn93(2.0, 6.0, FREQ, null).getId());
    }

    private static double totalRate(Double[][] q, Double[] freq) {
        double rate = 0.0;
        for (int i = 0; i < q.length; i++) rate -= freq[i] * q[i][i];
        return rate;
    }

    private static void assertMatrixEquals(Double[][] expected, Double[][] actual) {
        for (int i = 0; i < expected.length; i++)
            for (int j = 0; j < expected.length; j++)
                assertEquals(expected[i][j], actual[i][j], EPS, "[" + i + "][" + j + "]");
    }
}
