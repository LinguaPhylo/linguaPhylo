package lphy.base.evolution.likelihood;

import jebl.evolution.sequences.SequenceType;
import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.core.logger.LoggerUtils;
import lphy.core.model.GenerativeDistribution;
import lphy.core.model.Value;
import lphy.core.model.ValueUtils;
import lphy.core.simulator.RandomUtils;
import org.apache.commons.math3.random.RandomGenerator;

import java.util.*;

/**
 * Extract Alexei's code shared by {@link PhyloCTMC} and {@link PhyloCTMCSiteModel}
 * for all kinds of PhyloCTMC.
 * Created by Alexei Drummond on 2/02/20.
 * @author Alexei Drummond
 */
public abstract class AbstractPhyloCTMC implements GenerativeDistribution<Alignment>,PhyloLikelihood {

    public static final String treeParamName = "tree";
    public static final String muParamName = "mu";
    public static final String rootFreqParamName = "freq";
    public static final String branchRatesParamName = "branchRates";
    public static final String LParamName = "L";
    public static final String dataTypeParamName = "dataType";
    public static final String rootSeqParamName = "root";

    protected Value<TimeTree> tree;
    protected Value<Number> clockRate;
    // root freqs input
    protected Value<Double[]> freq;
    protected Value<Double[]> branchRates;
    protected Value<Integer> L;
    protected Value<SequenceType> dataType;
    protected RandomGenerator random;

    // these are all initialized in setup method.
    protected Value<Double[]> rootFreqs;
    protected SortedMap<String, Integer> idMap = new TreeMap<>();
    protected double[][] transProb;
    private int[] toVisible;
    // eigen decomposition of Q, and P(t) = exp(Q t) computed from it
    private TransitionProbability transitionProbability;


    public AbstractPhyloCTMC(Value<TimeTree> tree, Value<Number> clockRate, Value<Double[]> freq,
                             Value<Double[]> branchRates, Value<Integer> l, Value<SequenceType> dataType) {
        this.tree = tree;
        this.clockRate = clockRate;

        // Root frequencies should sum to 1.
        if (freq != null) {
            this.freq = freq;

            double sum = ValueUtils.sum(freq);
            double tolerance = 1e-12;

            if (Math.abs(sum - 1.0) > tolerance) {
                throw new IllegalArgumentException(
                        "Root frequencies should sum to 1, but sum to " +
                                sum + "! " + freq
                );
            }
        }

        this.branchRates = branchRates;
        this.L = l;
        this.dataType = dataType;

        this.random = RandomUtils.getRandom();

        Double[] treeBranchRates = tree.value().getBranchRates();

        if (treeBranchRates != null && treeBranchRates.length > 0) {
            if (this.branchRates != null) { // have branchRates from input but tree also has branch rates
                LoggerUtils.log.warning("PhyloCTMC has branchRates from input parameter and tree has branch rates, " +
                        "default to using input parameter branchRates.");
            } else { // if tree has branch rates, then use them
                this.branchRates = new Value<>("branchRates", treeBranchRates);
            }
        }
        //        checkCompatibilities();
    }

    //+++ protected methods +++//

    // check parameters compatibility
    protected abstract void checkCompatibilities();

    // return site count
    protected abstract int getSiteCount();

    // return Q matrix
    protected abstract Double[][] getQ();

    // flags when asymmetric rate matrix used
    protected boolean canReturnComplexDiagonalization() {
        return false;
    }

    // maps Q's states to the states written to the alignment; null writes them unchanged
    protected int[] getVisibleStates() {
        return null;
    }

    // shared code in setup()
    protected void computePAndRootFreqs() {
        idMap.clear();
        // if internal nodes have id, then simulate sequences,
        // otherwise only sequences on tips.
        fillIdMap(tree.value(), idMap);

        Double[][] Qm = getQ();
        if (Qm == null)
            throw new IllegalArgumentException("matrix Q[][] must be provided !");
        // Q matrix row/column length
        final int numStates = Qm.length;

        transProb = new double[numStates][numStates];
        transitionProbability = new TransitionProbability(Qm, canReturnComplexDiagonalization());

        toVisible = getVisibleStates();
        if (toVisible != null && toVisible.length != numStates)
            throw new IllegalArgumentException("visibleStates() has " + toVisible.length +
                    " entries but Q has " + numStates + " states");

        rootFreqs = freq;
        if (rootFreqs == null) {
            rootFreqs = computeEquilibrium(transProb);
        }
    }

    protected void traverseTree(TimeTreeNode node, int nodeState, Alignment alignment,
                                int pos, double[][] transProb, double clockRate, double siteRate) {

        if (node.isLeaf() || (node.isSingleChildNonOrigin() && node.getId() != null)) {
            alignment.setState(node.getLeafIndex(), pos, toVisible == null ? nodeState : toVisible[nodeState]);
        }
        List<TimeTreeNode> children = node.getChildren();
        for (TimeTreeNode child : children) {
            double branchLength = siteRate * clockRate * (node.getAge() - child.getAge());

            if (branchRates != null) {
                branchLength *= branchRates.value()[child.getIndex()];
            }

            getBranchTransitionProbabilities(node, child, branchLength, transProb);
            // draw state from Q
            int state = drawState(transProb[nodeState]);

            traverseTree(child, state, alignment, pos, transProb, clockRate, siteRate);
        }
    }

    //+++ public and getter +++//

    // setup() before sample()
    public void setup() {
        // overwrite the default if more setup
        computePAndRootFreqs();
    }

    public Value<Double[]> getBranchRates() {
        return branchRates;
    }

    public Value<Number> getClockRate() {
        return clockRate;
    }

    public Value<TimeTree> getTree() {
        return tree;
    }

    public SequenceType getDataType() {
        if (dataType == null) return SequenceType.NUCLEOTIDE;
        return dataType.value();
    }

    /**
     * Transition probabilities along the branch from parent to child, whose length (in expected substitutions)
     * is branchLength. Override if they depend on more than the branch length, e.g. epochs.
     */
    protected void getBranchTransitionProbabilities(TimeTreeNode parent, TimeTreeNode child, double branchLength, double[][] transProb) {
        getTransitionProbabilities(branchLength, transProb);
    }

    // make public for unit test
    public void getTransitionProbabilities(double branchLength, double[][] transProbs) {
        transitionProbability.getTransitionProbabilities(branchLength, transProbs);
    }

    //+++ private methods +++//

    private Value<Double[]> computeEquilibrium(double[][] transProb) {
        getTransitionProbabilities(100, transProb);
        Double[] freqs = new Double[transProb.length];
        for (int i = 0; i < freqs.length; i++) {
            freqs[i] = transProb[0][i];
            for (int j = 1; j < freqs.length; j++) {
                if (Math.abs(transProb[0][i] - transProb[j][i]) > 1e-5) {
                    System.out.println("WARNING: branch length used to get equilibrium distribution was not long enough!");
                }

            }
        }
        if (canReturnComplexDiagonalization()) {
            LoggerUtils.log.warning("Complex eigen decomposition methods being used.");
        }

        return new Value<>(null, freqs);
    }

    private boolean isValidIntegers(Map<String, Integer> idMap) {
        Collection<Integer> indices = idMap.values();

        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;

        for (Integer i : indices) {
            if (i < min) min = i;
            if (i > max) max = i;
        }

        return (min == 0) && (max == idMap.size()-1);
    }

    private int nextValue(SortedMap<String, Integer> idMap) {
        int nextValue = 0;
        for (Integer j : idMap.values()) {
            if (j >= nextValue) nextValue = j + 1;
        }
        return nextValue;
    }

    private void fillIdMap(TimeTree tree, SortedMap<String, Integer> idMap) {
        fillIdMap(tree.getRoot(), idMap, true);
        if (!isValidIntegers(idMap)) {
            idMap.clear();
            fillIdMap(tree.getRoot(), idMap, false);
        }
    }

    private void fillIdMap(TimeTreeNode node, SortedMap<String, Integer> idMap, boolean parseIntegers) {
        // if internal nodes have id, then simulate sequences, otherwise only sequences on tips.
        if (node.isLeaf() || node.getId() != null) {

            Integer id = idMap.get(node.getId());
            if (id == null) {
                if (parseIntegers) {
                    try {
                        id = Integer.parseInt(node.getId());
                    } catch (NumberFormatException ignored) {
                        id = nextValue(idMap);
                    }
                } else {
                    id = nextValue(idMap);
                }
                idMap.put(node.getId(), id);
                node.setLeafIndex(id);
            } else {
                node.setLeafIndex(id);
            }
        }
        for (TimeTreeNode child : node.getChildren()) {
            fillIdMap(child, idMap, parseIntegers);
        }

    }

    private int drawState(double[] p) {
        double U = random.nextDouble();
        double totalP = p[0];
        if (U <= totalP) return 0;
        for (int i = 1; i < p.length; i++) {
            totalP += p[i];
            if (U <= totalP) return i;
        }
        if (Math.abs(totalP - 1.0) < 1e-6) return p.length - 1;
        throw new RuntimeException("p vector should add to 1.0 but adds to " + totalP +  " instead.");
    }

}
