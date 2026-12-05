package lphy.base.evolution.likelihood;

import jebl.evolution.sequences.SequenceType;
import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.alignment.SimpleAlignment;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.core.model.RandomVariable;
import lphy.core.model.Value;
import lphy.core.model.ValueUtils;
import lphy.core.model.annotation.GeneratorCategory;
import lphy.core.model.annotation.GeneratorInfo;
import lphy.core.model.annotation.ParameterInfo;

import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Phylogenetic CTMC with two instantaneous rate matrices, Q1 and Q2, that switch through time.
 * Time (age, before present) is cut into epochs by {@link #epochAgesParamName}:
 * epoch 0 is [0, epochAges[0]), epoch k is [epochAges[k-1], epochAges[k]),
 * and the last epoch is [epochAges[n-1], infinity).
 * Each epoch uses Q1 or Q2 (modelIndex[k] = 0 or 1), scaled by epochRates[k].
 * Along a branch the transition probability is the product of the per-epoch
 * transition probabilities, from the oldest (parent end) to the youngest (child end),
 * the same as beastlabs EpochSubstitutionModel.
 */
public class EpochPhyloCTMC extends AbstractPhyloCTMC {

    public static final String Q1ParamName = "Q1";
    public static final String Q2ParamName = "Q2";
    public static final String epochAgesParamName = "epochAges";
    public static final String modelIndexParamName = "modelIndex";
    public static final String epochRatesParamName = "epochRates";
    public static final String relativeRatesParamName = "relativeRates";
    public static final String siteRatesParamName = PhyloCTMC.siteRatesParamName;

    Value<Double[][]> Q1;
    Value<Double[][]> Q2;
    Value<Number[]> epochAges;
    Value<Integer[]> modelIndex;
    Value<Number[]> epochRates;
    Value<Number[]> relativeRates;
    Value<Double[]> siteRates;

    // initialised in setup()
    private TransitionProbability[] transitionProbabilities; // [0] for Q1, [1] for Q2
    private double[] boundaries;
    private int[] epochModel;
    private double[] epochRate;
    private double[][] segmentP;
    private double[][] productTmp;

    public EpochPhyloCTMC(@ParameterInfo(name = AbstractPhyloCTMC.treeParamName, verb = "on", narrativeName = "phylogenetic time tree", description = "the time tree.") Value<TimeTree> tree,
                          @ParameterInfo(name = AbstractPhyloCTMC.muParamName, narrativeName = "molecular clock rate", description = "the clock rate. Default value is 1.0.", optional = true) Value<Number> mu,
                          @ParameterInfo(name = AbstractPhyloCTMC.rootFreqParamName, verb = "are", narrativeName = "root frequencies", description = "the root probabilities. Optional parameter. If not specified then the equilibrium of the Q matrix of the epoch containing the root is used.", optional = true) Value<Double[]> rootFreq,
                          @ParameterInfo(name = Q1ParamName, narrativeName = "first instantaneous rate matrix", description = "the instantaneous rate matrix used in epochs with modelIndex 0.") Value<Double[][]> Q1,
                          @ParameterInfo(name = Q2ParamName, narrativeName = "second instantaneous rate matrix", description = "the instantaneous rate matrix used in epochs with modelIndex 1, same dimension as Q1.") Value<Double[][]> Q2,
                          @ParameterInfo(name = epochAgesParamName, narrativeName = "epoch boundaries", description = "the ages (before present, strictly increasing, > 0) at which the rate matrix switches. n boundaries give n+1 epochs.") Value<Number[]> epochAges,
                          @ParameterInfo(name = modelIndexParamName, description = "for each of the n+1 epochs (youngest first), 0 to use Q1 or 1 to use Q2. Defaults to alternating 0, 1, 0, 1, ... (Q1 for the youngest epoch).", optional = true) Value<Integer[]> modelIndex,
                          @ParameterInfo(name = epochRatesParamName, description = "for each of the n+1 epochs (youngest first), a rate multiplier. Defaults to 1.0.", optional = true) Value<Number[]> epochRates,
                          @ParameterInfo(name = relativeRatesParamName, description = "the rate of " + Q2ParamName + " relative to " + Q1ParamName +
                                  " (the reference, rate 1): one value, applied to every epoch that uses " + Q2ParamName + ", on top of " + epochRatesParamName +
                                  ". Same meaning as relativeRates of beastlabs EpochSubstitutionModel. Defaults to 1.0.", optional = true) Value<Number[]> relativeRates,
                          @ParameterInfo(name = siteRatesParamName, description = "a rate for each site in the alignment. Site rates are assumed to be 1.0 otherwise.", optional = true) Value<Double[]> siteRates,
                          @ParameterInfo(name = AbstractPhyloCTMC.branchRatesParamName, description = "a rate for each branch in the tree. Original branch rates are used if rates not given. Branch rates are assumed to be 1.0 otherwise.", optional = true) Value<Double[]> branchRates,
                          @ParameterInfo(name = AbstractPhyloCTMC.LParamName, narrativeName = "alignment length", description = "length of the alignment", optional = true) Value<Integer> L,
                          @ParameterInfo(name = AbstractPhyloCTMC.dataTypeParamName, description = "the data type used for simulations, default to nucleotide", narrativeName = "data type used for simulations", optional = true) Value<SequenceType> dataType) {

        super(tree, mu, rootFreq, branchRates, L, dataType);
        this.Q1 = Q1;
        this.Q2 = Q2;
        this.epochAges = epochAges;
        this.modelIndex = modelIndex;
        this.epochRates = epochRates;
        this.relativeRates = relativeRates;
        this.siteRates = siteRates;

        checkCompatibilities();
    }

    @Override
    protected void checkCompatibilities() {
        if (Q1.value().length != Q2.value().length)
            throw new IllegalArgumentException(Q1ParamName + " and " + Q2ParamName + " must have the same dimension, but have " +
                    Q1.value().length + " and " + Q2.value().length + " states!");

        Number[] ages = epochAges.value();
        for (int i = 0; i < ages.length; i++) {
            double a = ages[i].doubleValue();
            if (a <= 0)
                throw new IllegalArgumentException(epochAgesParamName + " must be > 0, but " + epochAgesParamName + "[" + i + "] = " + a);
            if (i > 0 && a <= ages[i - 1].doubleValue())
                throw new IllegalArgumentException(epochAgesParamName + " must be strictly increasing!");
        }
        int numEpochs = ages.length + 1;

        if (modelIndex != null) {
            Integer[] idx = modelIndex.value();
            if (idx.length != numEpochs)
                throw new IllegalArgumentException(modelIndexParamName + " must have one entry per epoch (" + numEpochs +
                        " = " + epochAgesParamName + " length + 1), but has " + idx.length + "!");
            for (Integer i : idx) {
                if (i == null || (i != 0 && i != 1))
                    throw new IllegalArgumentException(modelIndexParamName + " values must be 0 (" + Q1ParamName + ") or 1 (" +
                            Q2ParamName + "), but got " + i + "!");
            }
        }

        if (epochRates != null && epochRates.value().length != numEpochs)
            throw new IllegalArgumentException(epochRatesParamName + " must have one entry per epoch (" + numEpochs + "), but has " +
                    epochRates.value().length + "!");

        if (relativeRates != null) {
            Number[] rr = relativeRates.value();
            if (rr.length != 1)
                throw new IllegalArgumentException(relativeRatesParamName + " must have one entry (the rate of " + Q2ParamName +
                        " relative to " + Q1ParamName + "), but has " + rr.length + "!");
            if (!(rr[0].doubleValue() > 0))
                throw new IllegalArgumentException(relativeRatesParamName + " must be > 0, but is " + rr[0] + "!");
        }

        if (L != null && siteRates != null && L.value() != siteRates.value().length)
            throw new RuntimeException(AbstractPhyloCTMC.LParamName + " and " + siteRatesParamName + " have incompatible values!");
    }

    @Override
    protected int getSiteCount() {
        if (L != null) return L.value();
        if (siteRates != null) return siteRates.value().length;
        throw new RuntimeException("One of " + AbstractPhyloCTMC.LParamName + " or " + siteRatesParamName + " must be specified.");
    }

    /**
     * Used by {@link AbstractPhyloCTMC#computePAndRootFreqs()} for the root frequencies:
     * the matrix of the epoch that contains the root.
     */
    @Override
    protected Double[][] getQ() {
        initEpochs();
        int rootEpoch = epochOf(tree.value().getRoot().getAge());
        return getQ(epochModel[rootEpoch]);
    }

    /** @param model 0 for Q1, 1 for Q2 */
    private Double[][] getQ(int model) {
        return (model == 0 ? Q1 : Q2).value();
    }

    /**
     * Epoch matrices are typically non-reversible, and the complex (Colt) eigen system
     * also handles reversible matrices correctly, so always use it.
     */
    @Override
    protected boolean canReturnComplexDiagonalization() {
        return true;
    }

    @Override
    public void setup() {
        super.setup(); // id map, root frequencies
        initEpochs();
        transitionProbabilities = new TransitionProbability[]{
                new TransitionProbability(Q1.value(), true),
                new TransitionProbability(Q2.value(), true)};
        int numStates = Q1.value().length;
        segmentP = new double[numStates][numStates];
        productTmp = new double[numStates][numStates];
    }

    private void initEpochs() {
        Number[] ages = epochAges.value();
        int numEpochs = ages.length + 1;
        boundaries = new double[ages.length];
        epochModel = new int[numEpochs];
        epochRate = new double[numEpochs];
        for (int i = 0; i < ages.length; i++) boundaries[i] = ages[i].doubleValue();
        for (int k = 0; k < numEpochs; k++) {
            epochModel[k] = (modelIndex == null) ? k % 2 : modelIndex.value()[k];
            epochRate[k] = (epochRates == null) ? 1.0 : epochRates.value()[k].doubleValue();
            if (relativeRates != null && epochModel[k] == 1)
                epochRate[k] *= relativeRates.value()[0].doubleValue();
        }
    }

    /** @return the epoch containing this age: the number of boundaries <= age. */
    int epochOf(double age) {
        int k = 0;
        while (k < boundaries.length && boundaries[k] <= age) k++;
        return k;
    }

    /**
     * Transition probabilities from the parent (older) to the child (younger) end of a branch.
     * @param parentAge  age of the parent node
     * @param childAge   age of the child node
     * @param rate       product of clock, site and branch rates (substitutions per unit time)
     * @param P          output, P[parentState][childState]
     */
    public void getBranchTransitionProbabilities(double parentAge, double childAge, double rate, double[][] P) {
        final int n = P.length;
        boolean first = true;
        // walk from the oldest epoch on the branch down to the youngest
        for (int k = epochOf(parentAge); k >= 0; k--) {
            double lower = (k == 0) ? 0.0 : boundaries[k - 1];
            double upper = (k == boundaries.length) ? Double.POSITIVE_INFINITY : boundaries[k];
            double duration = Math.min(parentAge, upper) - Math.max(childAge, lower);
            if (duration > 0) {
                transitionProbabilities[epochModel[k]].getTransitionProbabilities(rate * epochRate[k] * duration, segmentP);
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

    private void traverseEpochTree(TimeTreeNode node, int nodeState, Alignment alignment, int pos,
                                   double clockRate, double siteRate) {
        if (node.isLeaf() || (node.isSingleChildNonOrigin() && node.getId() != null)) {
            alignment.setState(node.getLeafIndex(), pos, nodeState);
        }
        List<TimeTreeNode> children = node.getChildren();
        for (TimeTreeNode child : children) {
            double rate = siteRate * clockRate;
            if (branchRates != null) rate *= branchRates.value()[child.getIndex()];

            getBranchTransitionProbabilities(node.getAge(), child.getAge(), rate, transProb);
            int state = drawState(transProb[nodeState]);

            traverseEpochTree(child, state, alignment, pos, clockRate, siteRate);
        }
    }

    private int drawState(double[] p) {
        double U = random.nextDouble();
        double totalP = 0;
        for (int i = 0; i < p.length; i++) {
            totalP += p[i];
            if (U <= totalP) return i;
        }
        if (Math.abs(totalP - 1.0) < 1e-6) return p.length - 1;
        throw new RuntimeException("p vector should add to 1.0 but adds to " + totalP + " instead.");
    }

    @GeneratorInfo(name = "EpochPhyloCTMC", verbClause = "is assumed to have evolved under",
            narrativeName = "epoch phylogenetic continuous time Markov process",
            category = GeneratorCategory.PHYLO_LIKELIHOOD,
            description = "The phylogenetic continuous-time Markov chain distribution where the instantaneous rate matrix " +
                    "switches between Q1 and Q2 at given ages (epochs). A sequence is simulated for every leaf node, " +
                    "and every direct ancestor node with an id.")
    public RandomVariable<Alignment> sample() {
        setup();

        SequenceType dt = (dataType == null) ? SequenceType.NUCLEOTIDE : dataType.value();
        int length = getSiteCount();
        Alignment a = new SimpleAlignment(idMap, length, dt);
        double mu = (this.clockRate == null) ? 1.0 : ValueUtils.doubleValue(clockRate);

        Double[] rf = rootFreqs.value();
        double[] rootP = new double[rf.length];
        for (int i = 0; i < rf.length; i++) rootP[i] = rf[i];

        for (int i = 0; i < length; i++) {
            int rootState = drawState(rootP);
            traverseEpochTree(tree.value().getRoot(), rootState, a, i, mu,
                    (siteRates == null) ? 1.0 : siteRates.value()[i]);
        }

        return new RandomVariable<>("D", a, this);
    }

    @Override
    public SortedMap<String, Value> getParams() {
        SortedMap<String, Value> map = new TreeMap<>();
        map.put(AbstractPhyloCTMC.treeParamName, tree);
        if (clockRate != null) map.put(AbstractPhyloCTMC.muParamName, clockRate);
        if (freq != null) map.put(AbstractPhyloCTMC.rootFreqParamName, freq);
        map.put(Q1ParamName, Q1);
        map.put(Q2ParamName, Q2);
        map.put(epochAgesParamName, epochAges);
        if (modelIndex != null) map.put(modelIndexParamName, modelIndex);
        if (epochRates != null) map.put(epochRatesParamName, epochRates);
        if (relativeRates != null) map.put(relativeRatesParamName, relativeRates);
        if (siteRates != null) map.put(siteRatesParamName, siteRates);
        if (branchRates != null) map.put(AbstractPhyloCTMC.branchRatesParamName, branchRates);
        if (L != null) map.put(AbstractPhyloCTMC.LParamName, L);
        if (dataType != null) map.put(AbstractPhyloCTMC.dataTypeParamName, dataType);
        return map;
    }

    @Override
    public void setParam(String paramName, Value value) {
        if (paramName.equals(AbstractPhyloCTMC.treeParamName)) tree = value;
        else if (paramName.equals(AbstractPhyloCTMC.muParamName)) clockRate = value;
        else if (paramName.equals(AbstractPhyloCTMC.rootFreqParamName)) freq = value;
        else if (paramName.equals(Q1ParamName)) Q1 = value;
        else if (paramName.equals(Q2ParamName)) Q2 = value;
        else if (paramName.equals(epochAgesParamName)) epochAges = value;
        else if (paramName.equals(modelIndexParamName)) modelIndex = value;
        else if (paramName.equals(epochRatesParamName)) epochRates = value;
        else if (paramName.equals(relativeRatesParamName)) relativeRates = value;
        else if (paramName.equals(siteRatesParamName)) siteRates = value;
        else if (paramName.equals(AbstractPhyloCTMC.branchRatesParamName)) branchRates = value;
        else if (paramName.equals(AbstractPhyloCTMC.LParamName)) L = value;
        else if (paramName.equals(AbstractPhyloCTMC.dataTypeParamName)) dataType = value;
        else throw new RuntimeException("Unrecognised parameter name: " + paramName);
    }

    public Value<Double[][]> getQ1() {
        return Q1;
    }

    public Value<Double[][]> getQ2() {
        return Q2;
    }

    public Value<Number[]> getEpochAges() {
        return epochAges;
    }

    public Value<Integer[]> getModelIndex() {
        return modelIndex;
    }

    public Value<Number[]> getEpochRates() {
        return epochRates;
    }

    public Value<Number[]> getRelativeRates() {
        return relativeRates;
    }

    public Value<Double[]> getSiteRates() {
        return siteRates;
    }
}
