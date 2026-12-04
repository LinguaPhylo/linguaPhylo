package lphy.base.evolution.substitutionmodel;

import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.coalescent.Coalescent;
import lphy.base.evolution.datatype.Binary;
import lphy.base.evolution.likelihood.PhyloCTMC;
import lphy.base.evolution.tree.TimeTree;
import lphy.core.model.RandomVariable;
import lphy.core.model.Value;
import lphy.core.model.ValueUtils;
import lphy.core.simulator.RandomUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * mode = BEAST -- using classic BEAST implementation, reversible iff hfrequencies = (0.5, 0.5)
 * FLAGS: reversible = false, TSParameterisation = false
 *
 * [ -(a*p1)-s ,   a*p1    ,    s   ,   0   ]
 * [   a*p0    , -(a*p0)-s ,    0   ,   s   ]
 * [    s      ,     0     ,  -p1-s ,  p1   ]
 * [    0      ,     s     ,    p0  , -p0-s ]
 *
 * equilibrium frequencies
 * [ p0 * f0, p1, * f0, p0 * f1, p1, * f1 ]
 */
class BinaryCovarionTest {

    Value<Number> alpha = new Value<>("alpha", 0.01);
    Value<Number> s = new Value<>("switchRate", 0.1);

    RandomVariable<TimeTree> tree;

    @BeforeEach
    void setUp() {
        // tree
        Coalescent coalescent = new Coalescent(new Value<>("theta", 10.0),
                new Value<>("n", 10), null);
        tree = coalescent.sample();
        // only tip labels are used in the follow code
    }

    @Test
    void testQAndFreqs() {
        Value<Number[]> vfreq = new Value<>("fVisibleStates", new Number[]{0.2, 0.8});
        Value<Number[]> hfreq = new Value<>("fHiddenStates", new Number[]{0.5, 0.5});

        BinaryCovarion binaryCovarion = new BinaryCovarion(alpha, s, vfreq, hfreq,
                new Value<>("meanRate", 1.0));
        Value<Double[][]> Q = binaryCovarion.apply();
        System.out.println("Q matrix: " + Arrays.deepToString(Q.value()));

        // 1st row of Q matrix
        assertArrayEquals(new double[]{-0.6683, 0.0495, 0.6188, 0.0},
                ArrayUtils.toPrimitive(Q.value()[0]), 1e-3);

        // test freqs
        Double[] freqs = binaryCovarion.getFrequencies(ValueUtils.doubleArrayValue(vfreq),
                ValueUtils.doubleArrayValue(hfreq));
        assertArrayEquals(new double[]{0.1, 0.4, 0.1, 0.4}, ArrayUtils.toPrimitive(freqs), 1e-10);

    }

    @Test
    void testQAndFreqs2() {
        Value<Number[]> vfreq = new Value<>("fVisibleStates", new Number[]{0.2, 0.8});
        Value<Number[]> hfreq = new Value<>("fHiddenStates", new Number[]{0.1, 0.9});

        BinaryCovarion binaryCovarion = new BinaryCovarion(alpha, s, vfreq, hfreq,
                new Value<>("meanRate", 1.0));
        Value<Double[][]> Q = binaryCovarion.apply();
        System.out.println("Q matrix: " + Arrays.deepToString(Q.value()));

        // 1st row of Q matrix
        assertArrayEquals(new double[]{-0.3745, 0.0277, 0.3468, 0.0},
                ArrayUtils.toPrimitive(Q.value()[0]), 1e-3);

        // test freqs
        Double[] freqs = binaryCovarion.getFrequencies(ValueUtils.doubleArrayValue(vfreq),
                ValueUtils.doubleArrayValue(hfreq));
        assertArrayEquals(new double[]{0.02, 0.08, 0.18, 0.72}, ArrayUtils.toPrimitive(freqs), 1e-10);
    }


    @Test
    void testTransProbWithEqualHFreqs() {
        double d = 0.05 + RandomUtils.getRandom().nextDouble() * 0.9;
        Value<Number[]> vfreq = new Value<>("fVisibleStates", new Number[]{d, 1.0 - d});
        Value<Number[]> hfreq = new Value<>("fHiddenStates", new Number[]{0.5, 0.5});

        BinaryCovarion binaryCovarion = new BinaryCovarion(alpha, s, vfreq, hfreq,
                new Value<>("meanRate", 1.0));
        Value<Double[][]> Q = binaryCovarion.apply();
        System.out.println("Q matrix: " + Arrays.deepToString(Q.value()));

        PhyloCTMC phyloCTMC = new PhyloCTMC(tree, null, null, Q,
                null, null, new Value<>("L", 100), null, null);
        // not simulate sequences, so ignore sample(), then tree stats and L should not affect the result
        phyloCTMC.setup();

        double[][] p = new double[4][4];
        // branchLength = 100
        phyloCTMC.getTransitionProbabilities(100, p);
        System.out.println("Actual: " + Arrays.deepToString(p));

        // freqs
        Double[] freqs = binaryCovarion.getFrequencies(ValueUtils.doubleArrayValue(vfreq),
                ValueUtils.doubleArrayValue(hfreq));
        System.out.println("Expected 1st row : " + Arrays.toString(freqs));

        // 1st row of p matrix
        for (int j = 0; j < 4; j++) {
            assertEquals(freqs[j], p[0][j], 1e-3);
        }

    }

    // have to fix vf and hf
    @Test
    void testTransProbWithUnEqualHFreqs() {
        Value<Number[]> vfreq = new Value<>("fVisibleStates", new Number[]{0.2, 0.8});
        Value<Number[]> hfreq = new Value<>("fHiddenStates", new Number[]{0.1, 0.9});

        BinaryCovarion binaryCovarion = new BinaryCovarion(alpha, s, vfreq, hfreq,
                new Value<>("meanRate", 1.0));
        Value<Double[][]> Q = binaryCovarion.apply();
        System.out.println("Q matrix: " + Arrays.deepToString(Q.value()));

        PhyloCTMC phyloCTMC = new PhyloCTMC(tree, null, null, Q,
                null, null, new Value<>("L", 100), null, null);
        // not simulate sequences, so ignore sample(), then tree stats and L should not affect the result
        phyloCTMC.setup();

        double[][] p = new double[4][4];
        // branchLength = 1000 TODO why 1000 for this unequ but 100 for equ?
        phyloCTMC.getTransitionProbabilities(1000, p);
        System.out.println("Actual: " + Arrays.deepToString(p));

        double[] expectedP = new double[]{0.1, 0.4, 0.1, 0.4};
        System.out.println("Expected 1st row : " + Arrays.toString(expectedP));
        // 1st row of p matrix
        for (int j = 0; j < 4; j++) {
            assertEquals(expectedP[j], p[0][j], 1e-3);
        }

    }

    // hidden (slow) states 2 and 3 must be recorded as visible 0 and 1, not as '?' and '-'
    @Test
    void testSimulatedStatesAreVisible() {
        Value<Number[]> vfreq = new Value<>("fVisibleStates", new Number[]{0.2, 0.8});
        Value<Number[]> hfreq = new Value<>("fHiddenStates", new Number[]{0.5, 0.5});
        Value<Double[][]> Q = new BinaryCovarion(alpha, s, vfreq, hfreq,
                new Value<>("meanRate", 1.0)).apply();

        Alignment a = new PhyloCTMC(tree, null, null, Q, null, null, new Value<>("L", 200),
                new Value<>("dataType", Binary.getInstance()), null).sample().value();

        for (int i = 0; i < a.ntaxa(); i++)
            for (int j = 0; j < a.nchar(); j++) {
                int state = a.getState(i, j);
                assertTrue(state == 0 || state == 1, "hidden state leaked: " + state);
            }
    }

}