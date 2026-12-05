package lphy.base.evolution.likelihood;

import lphy.base.evolution.eigensystem.ComplexColtEigenSystem;
import lphy.base.evolution.eigensystem.EigenDecompositionExt;
import lphy.base.evolution.eigensystem.EigenSystem;
import org.apache.commons.math3.linear.Array2DRowRealMatrix;
import org.apache.commons.math3.linear.EigenDecomposition;
import org.apache.commons.math3.linear.RealVector;
import org.apache.commons.math3.util.FastMath;

/**
 * Eigen decomposition of one instantaneous rate matrix Q, and the transition
 * probabilities P(t) = exp(Q t) computed from it.
 * Real eigen system for reversible Q, complex (Colt) eigen system for non-reversible Q.
 * Extracted from {@link AbstractPhyloCTMC} so that several Q matrices can be used at once
 * (e.g. {@link EpochPhyloCTMC}).
 * @author Alexei Drummond
 */
public class TransitionProbability {

    private final int numStates;
    private final boolean complex;

    private double[][] Ievc;
    private double[][] Evec;
    private double[] Eval;
    private final double[][] iexp;

    // kept for access by subclasses of AbstractPhyloCTMC
    EigenSystem complexEigenSystem;
    EigenDecompositionExt complexDecomposition;

    /**
     * @param Qm       instantaneous rate matrix
     * @param complex  true to use the complex eigen decomposition, required for non-reversible Q
     */
    public TransitionProbability(Double[][] Qm, boolean complex) {
        if (Qm == null)
            throw new IllegalArgumentException("matrix Q[][] must be provided !");
        this.numStates = Qm.length;
        this.complex = complex;
        iexp = new double[numStates][numStates];

        if (!complex) {
            double[][] primitive = new double[numStates][numStates];
            for (int i = 0; i < numStates; i++) {
                for (int j = 0; j < numStates; j++) {
                    primitive[i][j] = Qm[i][j];
                }
            }
            Array2DRowRealMatrix Qmatrix = new Array2DRowRealMatrix(primitive);

            EigenDecomposition decomposition = new EigenDecomposition(Qmatrix);
            Eval = decomposition.getRealEigenvalues();
            Ievc = new double[numStates][numStates];

            // Eigen vectors
            Evec = new double[numStates][numStates];
            for (int i = 0; i < numStates; i++) {
                RealVector evec = decomposition.getEigenvector(i);
                for (int j = 0; j < numStates; j++) {
                    Evec[j][i] = evec.getEntry(j);
                }
            }

            luinverse(Evec, Ievc, numStates);
        } else {
            getComplexEigen(Qm);
        }
    }

    public int getNumStates() {
        return numStates;
    }

    public boolean isComplex() {
        return complex;
    }

    /**
     * @param branchLength  expected substitutions (Q t)
     * @param transProbs    output, P(branchLength), numStates x numStates
     */
    public void getTransitionProbabilities(double branchLength, double[][] transProbs) {
        // regular method
        if (!complex) {
            int i, j, k;
            double temp;

            for (i = 0; i < numStates; i++) {
                temp = FastMath.exp(branchLength * Eval[i]);
                for (j = 0; j < numStates; j++) {
                    iexp[i][j] = Ievc[i][j] * temp;
                }
            }

            for (i = 0; i < numStates; i++) {
                for (j = 0; j < numStates; j++) {
                    temp = 0.0;
                    for (k = 0; k < numStates; k++) {
                        temp += Evec[i][k] * iexp[k][j];
                    }
                    transProbs[i][j] = FastMath.abs(temp);
                }
            }
        } else getComplexTransitionProbabilities(branchLength, transProbs);
    }

    // gets complex eigensystem with colt dependency
    private void getComplexEigen(Double[][] Qm) {
        complexEigenSystem = new ComplexColtEigenSystem(numStates);
        complexDecomposition = complexEigenSystem.decomposeMatrix(Qm);
        Eval = complexDecomposition.getEigenValues();

        Evec = new double[numStates][numStates];
        Ievc = new double[numStates][numStates];
        double[] evec = complexDecomposition.getEigenVectors();
        double[] ievc = complexDecomposition.getInverseEigenVectors();
        int x = 0;
        for (int i = 0; i < numStates; i++) {
            for (int j = 0; j < numStates; j++) {
                Evec[i][j] = evec[x];
                Ievc[i][j] = ievc[x];
                x++;
            }
        }
    }

    // nonreversible Q matrix eigen decomposition
    private void getComplexTransitionProbabilities(double branchLength, double[][] transProbs) {
        double temp;
        double[] Ievc2 = new double[numStates * numStates];
        double[] Evec2 = new double[numStates * numStates];

        double[] EvalImag = new double[numStates];
        System.arraycopy(Eval, numStates, EvalImag, 0, numStates);
        int k = 0;
        for (int i = 0; i < numStates; i++) {
            for (int j = 0; j < numStates; j++) {
                Ievc2[k] = Ievc[i][j];
                Evec2[k] = Evec[i][j];
                k++;
            }
        }
        for (int i = 0; i < numStates; i++) {

            if (EvalImag[i] == 0) {
                // 1x1 block
                temp = Math.exp(branchLength * Eval[i]);
                for (int j = 0; j < numStates; j++) {
                    iexp[i][j] = Ievc2[i * numStates + j] * temp;
                }
            } else {
                // 2x2 conjugate block
                // If A is 2x2 with complex conjugate pair eigenvalues a +/- bi, then
                // exp(At) = exp(at)*( cos(bt)I + \frac{sin(bt)}{b}(A - aI)).
                int i2 = i + 1;
                double b = EvalImag[i];
                double expat = Math.exp(branchLength * Eval[i]);
                double expatcosbt = expat * Math.cos(branchLength * b);
                double expatsinbt = expat * Math.sin(branchLength * b);

                for (int j = 0; j < numStates; j++) {
                    iexp[i][j] = expatcosbt * Ievc2[i * numStates + j] +
                            expatsinbt * Ievc2[i2 * numStates + j];
                    iexp[i2][j] = expatcosbt * Ievc2[i2 * numStates + j] -
                            expatsinbt * Ievc2[i * numStates + j];
                }
                i++; // processed two conjugate rows
            }
        }

        for (int i = 0; i < numStates; i++) {
            for (int j = 0; j < numStates; j++) {
                temp = 0.0;
                for (k = 0; k < numStates; k++) {
                    temp += Evec2[i * numStates + k] * iexp[k][j];
                }
                transProbs[i][j] = Math.abs(temp);
            }
        }

    }

    private static double EPSILON = 2.220446049250313E-16;

    private static void luinverse(double[][] inmat, double[][] imtrx, int size) throws IllegalArgumentException {
        int i, j, k, l, maxi = 0, idx, ix, jx;
        double sum, tmp, maxb, aw;
        int[] index;
        double[] wk;
        double[][] omtrx;


        index = new int[size];
        omtrx = new double[size][size];

        /* copy inmat to omtrx */
        for (i = 0; i < size; i++) {
            for (j = 0; j < size; j++) {
                omtrx[i][j] = inmat[i][j];
            }
        }

        wk = new double[size];
        aw = 1.0;
        for (i = 0; i < size; i++) {
            maxb = 0.0;
            for (j = 0; j < size; j++) {
                if (Math.abs(omtrx[i][j]) > maxb) {
                    maxb = Math.abs(omtrx[i][j]);
                }
            }
            if (maxb == 0.0) {
                /* Singular matrix */
                System.err.println("Singular matrix encountered");
                throw new IllegalArgumentException("Singular matrix");
            }
            wk[i] = 1.0 / maxb;
        }
        for (j = 0; j < size; j++) {
            for (i = 0; i < j; i++) {
                sum = omtrx[i][j];
                for (k = 0; k < i; k++) {
                    sum -= omtrx[i][k] * omtrx[k][j];
                }
                omtrx[i][j] = sum;
            }
            maxb = 0.0;
            for (i = j; i < size; i++) {
                sum = omtrx[i][j];
                for (k = 0; k < j; k++) {
                    sum -= omtrx[i][k] * omtrx[k][j];
                }
                omtrx[i][j] = sum;
                tmp = wk[i] * Math.abs(sum);
                if (tmp >= maxb) {
                    maxb = tmp;
                    maxi = i;
                }
            }
            if (j != maxi) {
                for (k = 0; k < size; k++) {
                    tmp = omtrx[maxi][k];
                    omtrx[maxi][k] = omtrx[j][k];
                    omtrx[j][k] = tmp;
                }
                aw = -aw;
                wk[maxi] = wk[j];
            }
            index[j] = maxi;
            if (omtrx[j][j] == 0.0) {
                omtrx[j][j] = EPSILON;
            }
            if (j != size - 1) {
                tmp = 1.0 / omtrx[j][j];
                for (i = j + 1; i < size; i++) {
                    omtrx[i][j] *= tmp;
                }
            }
        }
        for (jx = 0; jx < size; jx++) {
            for (ix = 0; ix < size; ix++) {
                wk[ix] = 0.0;
            }
            wk[jx] = 1.0;
            l = -1;
            for (i = 0; i < size; i++) {
                idx = index[i];
                sum = wk[idx];
                wk[idx] = wk[i];
                if (l != -1) {
                    for (j = l; j < i; j++) {
                        sum -= omtrx[i][j] * wk[j];
                    }
                } else if (sum != 0.0) {
                    l = i;
                }
                wk[i] = sum;
            }
            for (i = size - 1; i >= 0; i--) {
                sum = wk[i];
                for (j = i + 1; j < size; j++) {
                    sum -= omtrx[i][j] * wk[j];
                }
                wk[i] = sum / omtrx[i][i];
            }
            for (ix = 0; ix < size; ix++) {
                imtrx[ix][jx] = wk[ix];
            }
        }
    }

}
