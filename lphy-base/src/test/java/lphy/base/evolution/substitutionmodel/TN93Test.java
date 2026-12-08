package lphy.base.evolution.substitutionmodel;

import lphy.core.model.Value;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TN93 is not registered, so scripts cannot call it and PhyloCTMCDataTypeTest does not cover it.
 * This checks its rate matrix directly.
 */
class TN93Test {

    @Test
    void rateMatrixIsValid() {
        Double[] freq = {0.1, 0.2, 0.3, 0.4};
        Double[][] q = new TN93(new Value<>(null, 2.0), new Value<>(null, 6.0),
                new Value<>(null, freq), null).apply().value();

        for (int i = 0; i < 4; i++) {
            double rowSum = 0.0;
            for (int j = 0; j < 4; j++) {
                assertTrue(Double.isFinite(q[i][j]), "Q[" + i + "][" + j + "] = " + q[i][j]);
                if (i != j) assertTrue(q[i][j] > 0.0, "Q[" + i + "][" + j + "] = " + q[i][j]);
                rowSum += q[i][j];
            }
            assertEquals(0.0, rowSum, 1e-12, "row " + i + " must sum to 0");
        }

        // freq is the stationary distribution: (freq Q)_j = 0 for every j
        for (int j = 0; j < 4; j++) {
            double flow = 0.0;
            for (int i = 0; i < 4; i++) flow += freq[i] * q[i][j];
            assertEquals(0.0, flow, 1e-12, "(freq Q)_" + j);
        }

        // normalised to one expected substitution per unit time
        double rate = 0.0;
        for (int i = 0; i < 4; i++) rate -= freq[i] * q[i][i];
        assertEquals(1.0, rate, 1e-12);

        // kappa1 scales A<->G (0<->2), kappa2 scales C<->T (1<->3), relative to transversions
        assertEquals(2.0, q[0][2] / freq[2] / (q[0][1] / freq[1]), 1e-12);
        assertEquals(6.0, q[1][3] / freq[3] / (q[1][0] / freq[0]), 1e-12);
    }
}
