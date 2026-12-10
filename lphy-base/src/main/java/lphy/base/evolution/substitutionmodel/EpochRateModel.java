package lphy.base.evolution.substitutionmodel;

import lphy.base.evolution.likelihood.TransitionProbability;

import java.util.Arrays;

/**
 * A time-dependent substitution process: K instantaneous rate matrices Q[0..K-1] that switch at given ages.
 * Time (age, before present) is cut into epochs by the epoch ages:
 * epoch 0 is [0, epochAges[0]), epoch k is [epochAges[k-1], epochAges[k]),
 * and the last epoch is [epochAges[n-1], infinity).
 * Epoch k uses Q[modelIndex[k]], scaled by its epoch rate.
 * Along a branch the transition probability is the product of the per-epoch
 * transition probabilities, from the oldest (parent end) to the youngest (child end),
 * the same as beastlabs EpochSubstitutionModel.
 * Created by {@link EpochRateMatrix}, and used as the Q of a PhyloCTMC.
 */
public class EpochRateModel {

    private final Double[][][] Q;
    private final double[] boundaries;
    private final int[] modelIndex;
    private final double[] epochRate;

    // created lazily: eigen decompositions and scratch matrices
    private TransitionProbability[] transitionProbabilities;
    private double[][] segmentP;
    private double[][] productTmp;

    /**
     * @param Q           the K rate matrices, same dimension
     * @param epochAges   n strictly increasing ages > 0, giving n+1 epochs
     * @param modelIndex  for each epoch (youngest first), the index of its matrix in Q
     * @param epochRate   for each epoch, the rate multiplier (including any relative rate of its matrix)
     */
    public EpochRateModel(Double[][][] Q, double[] epochAges, int[] modelIndex, double[] epochRate) {
        this.Q = Q;
        this.boundaries = epochAges;
        this.modelIndex = modelIndex;
        this.epochRate = epochRate;
        if (modelIndex.length != epochAges.length + 1 || epochRate.length != epochAges.length + 1)
            throw new IllegalArgumentException("modelIndex and epochRate need one entry per epoch (" + (epochAges.length + 1) + ") !");
    }

    public int getNumStates() {
        return Q[0].length;
    }

    public int getNumEpochs() {
        return boundaries.length + 1;
    }

    /** @return the rate matrix used in this epoch */
    public Double[][] getQ(int epoch) {
        return Q[modelIndex[epoch]];
    }

    /** @return the epoch containing this age: the number of boundaries <= age. */
    public int epochOf(double age) {
        int k = 0;
        while (k < boundaries.length && boundaries[k] <= age) k++;
        return k;
    }

    private void init() {
        if (transitionProbabilities != null) return;
        transitionProbabilities = new TransitionProbability[Q.length];
        // epoch matrices are typically non-reversible, and the complex (Colt) eigen system
        // also handles reversible matrices correctly, so always use it
        for (int j = 0; j < Q.length; j++)
            transitionProbabilities[j] = new TransitionProbability(Q[j], true);
        int n = getNumStates();
        segmentP = new double[n][n];
        productTmp = new double[n][n];
    }

    /**
     * Transition probabilities from the parent (older) to the child (younger) end of a branch.
     * @param parentAge  age of the parent node
     * @param childAge   age of the child node
     * @param rate       product of clock, site and branch rates (substitutions per unit time)
     * @param P          output, P[parentState][childState]
     */
    public void getBranchTransitionProbabilities(double parentAge, double childAge, double rate, double[][] P) {
        init();
        final int n = P.length;
        boolean first = true;
        // walk from the oldest epoch on the branch down to the youngest
        for (int k = epochOf(parentAge); k >= 0; k--) {
            double lower = (k == 0) ? 0.0 : boundaries[k - 1];
            double upper = (k == boundaries.length) ? Double.POSITIVE_INFINITY : boundaries[k];
            double duration = Math.min(parentAge, upper) - Math.max(childAge, lower);
            if (duration > 0) {
                transitionProbabilities[modelIndex[k]].getTransitionProbabilities(rate * epochRate[k] * duration, segmentP);
                if (first) {
                    for (int i = 0; i < n; i++) System.arraycopy(segmentP[i], 0, P[i], 0, n);
                    first = false;
                } else {
                    multiplyInPlace(P, segmentP, productTmp);
                }
            }
            if (lower <= childAge) break;
        }
        if (first) { // zero-length branch
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) P[i][j] = (i == j) ? 1.0 : 0.0;
        }
    }

    /** A = A * B, using tmp as scratch. */
    private static void multiplyInPlace(double[][] A, double[][] B, double[][] tmp) {
        final int n = A.length;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double s = 0;
                for (int k = 0; k < n; k++) s += A[i][k] * B[k][j];
                tmp[i][j] = s;
            }
        }
        for (int i = 0; i < n; i++) System.arraycopy(tmp[i], 0, A[i], 0, n);
    }

    @Override
    public String toString() {
        return "EpochRateModel(K=" + Q.length + ", epochAges=" + Arrays.toString(boundaries) +
                ", modelIndex=" + Arrays.toString(modelIndex) + ", epochRates=" + Arrays.toString(epochRate) + ")";
    }
}
