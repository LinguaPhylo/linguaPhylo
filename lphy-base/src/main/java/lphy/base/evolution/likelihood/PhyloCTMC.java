package lphy.base.evolution.likelihood;

import jebl.evolution.sequences.SequenceType;
import lphy.base.distribution.Categorical;
import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.alignment.SimpleAlignment;
import lphy.base.evolution.substitutionmodel.EpochRateMatrix;
import lphy.base.evolution.substitutionmodel.EpochRateModel;
import lphy.base.evolution.substitutionmodel.HiddenStateModel;
import lphy.core.vectorization.array.ArrayFunction;
import lphy.base.evolution.substitutionmodel.RateMatrix;
import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.core.model.Generator;
import lphy.core.model.RandomVariable;
import lphy.core.model.Value;
import lphy.core.model.ValueUtils;
import lphy.core.model.annotation.Citation;
import lphy.core.model.annotation.GeneratorCategory;
import lphy.core.model.annotation.GeneratorInfo;
import lphy.core.model.annotation.ParameterInfo;

import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Created by Alexei Drummond on 2/02/20.
 */
@Citation(
        value="Felsenstein, J. (1981). Evolutionary trees from DNA sequences: a maximum likelihood approach. Journal of molecular evolution, 17(6), 368-376.",
        title = "Evolutionary trees from DNA sequences: a maximum likelihood approach",
        year = 1981,
        authors = {"Felsenstein"},
        DOI="https://doi.org/10.1007/BF01734359")
public class PhyloCTMC extends AbstractPhyloCTMC {
    Value<Double[][]> Q; // to keep the input Value<Double[][]>
    Value<EpochRateModel> epochQ; // or the epoch rate model, if Q switches through time
    Value<Double[]> siteRates;
    Value<Alignment> rootSeq;

    public static final String QParamName = "Q";
    public static final String siteRatesParamName = "siteRates";


    public PhyloCTMC(@ParameterInfo(name = AbstractPhyloCTMC.treeParamName, verb = "on", narrativeName = "phylogenetic time tree", description = "the time tree.") Value<TimeTree> tree,
                     @ParameterInfo(name = AbstractPhyloCTMC.muParamName, narrativeName = "molecular clock rate", description = "the clock rate. Default value is 1.0.", optional = true) Value<Number> mu,
                     @ParameterInfo(name = AbstractPhyloCTMC.rootFreqParamName, verb = "are", narrativeName = "root frequencies", description = "the root probabilities. Optional parameter. If not specified then first row of e^{100*Q) is used.", optional = true) Value<Double[]> rootFreq,
                     @ParameterInfo(name = QParamName, phylospec = "qMatrix", narrativeName= "instantaneous rate matrix", description = "the instantaneous rate matrix.") Value<Double[][]> Q,
                     @ParameterInfo(name = siteRatesParamName, description = "a rate for each site in the alignment. Site rates are assumed to be 1.0 otherwise.",  optional = true) Value<Double[]> siteRates,
                     @ParameterInfo(name = AbstractPhyloCTMC.branchRatesParamName, description = "a rate for each branch in the tree. Original branch rates are used if rates not given. Branch rates are assumed to be 1.0 otherwise.", optional = true) Value<Double[]> branchRates,
                     @ParameterInfo(name = AbstractPhyloCTMC.LParamName, narrativeName= "alignment length",
                             description = "length of the alignment", optional = true) Value<Integer> L,
                     @ParameterInfo(name = AbstractPhyloCTMC.dataTypeParamName, description = "the data type used for simulations, default to nucleotide",
                             narrativeName = "data type used for simulations", optional = true) Value<SequenceType> dataType,
                     @ParameterInfo(name = AbstractPhyloCTMC.rootSeqParamName, narrativeName="root sequence", description = "root sequence, defaults to root sequence generated from equilibrium frequencies.", optional = true) Value<Alignment> rootSeq) {

        super(tree, mu, rootFreq, branchRates, L, dataType);
        this.Q = Q;
        this.siteRates = siteRates;

        if (rootSeq != null) {
            this.rootSeq = rootSeq;
        }

        checkCompatibilities();
    }

    /**
     * Q is an {@link EpochRateModel}: K rate matrices that switch at given ages, from {@link EpochRateMatrix}.
     * A root sequence is not supported with epochs (and its absence also keeps the Java erasure distinct).
     */
    public PhyloCTMC(@ParameterInfo(name = AbstractPhyloCTMC.treeParamName, verb = "on", narrativeName = "phylogenetic time tree", description = "the time tree.") Value<TimeTree> tree,
                     @ParameterInfo(name = AbstractPhyloCTMC.muParamName, narrativeName = "molecular clock rate", description = "the clock rate. Default value is 1.0.", optional = true) Value<Number> mu,
                     @ParameterInfo(name = AbstractPhyloCTMC.rootFreqParamName, verb = "are", narrativeName = "root frequencies", description = "the root probabilities. Optional parameter. If not specified then first row of e^{100*Q) is used.", optional = true) Value<Double[]> rootFreq,
                     @ParameterInfo(name = QParamName, narrativeName= "epoch rate matrix", description = "the instantaneous rate matrices switching through time, from epochRateMatrix.") Value<EpochRateModel> Q,
                     @ParameterInfo(name = siteRatesParamName, description = "a rate for each site in the alignment. Site rates are assumed to be 1.0 otherwise.",  optional = true) Value<Double[]> siteRates,
                     @ParameterInfo(name = AbstractPhyloCTMC.branchRatesParamName, description = "a rate for each branch in the tree. Original branch rates are used if rates not given. Branch rates are assumed to be 1.0 otherwise.", optional = true) Value<Double[]> branchRates,
                     @ParameterInfo(name = AbstractPhyloCTMC.LParamName, narrativeName= "alignment length",
                             description = "length of the alignment", optional = true) Value<Integer> L,
                     @ParameterInfo(name = AbstractPhyloCTMC.dataTypeParamName, description = "the data type used for simulations, default to nucleotide",
                             narrativeName = "data type used for simulations", optional = true) Value<SequenceType> dataType) {

        super(tree, mu, rootFreq, branchRates, L, dataType);
        this.epochQ = Q;
        this.siteRates = siteRates;

        checkCompatibilities();
    }

    @Override
    protected void checkCompatibilities() {
        // check L and siteRates compatibility
        if (L != null && siteRates != null && L.value() != siteRates.value().length) {
            throw new RuntimeException(AbstractPhyloCTMC.LParamName + " and " + siteRatesParamName + " have incompatible values!");
        }
        // check root sequence and alignment compatibility
        if (this.rootSeq != null) {
            int rootSeqLength = rootSeq.value().nchar();
            int alignmentLength = L.value();
            if (rootSeq != null && rootSeqLength != alignmentLength) {
                throw new RuntimeException("Length of root sequence " + AbstractPhyloCTMC.rootSeqParamName + " = " + rootSeqLength +
                        " is not equal to alignment length " + AbstractPhyloCTMC.LParamName + " = " + alignmentLength);
            }
        }
    }

    @Override
    protected int getSiteCount() {
        if (L != null) return L.value();
        if (siteRates != null) return siteRates.value().length;
        throw new RuntimeException("One of " + AbstractPhyloCTMC.LParamName + " or " + siteRatesParamName + " must be specified.");
    }

    @Override
    protected Double[][] getQ() {
        if (epochQ != null) {
            // the matrix of the epoch containing the root, for the default root frequencies
            EpochRateModel epochRateModel = epochQ.value();
            return epochRateModel.getQ(epochRateModel.epochOf(tree.value().getRoot().getAge()));
        }
        return Objects.requireNonNull(Q).value();
    }

    @Override
    protected boolean canReturnComplexDiagonalization() {
        // epoch matrices are typically non-reversible: always use the complex eigen system
        if (epochQ != null) return true;
        // check whether Q matrix will require complex eigensystems
        Generator generator = getQValue().getGenerator();
        if (generator instanceof RateMatrix rateMatrix && rateMatrix.canReturnComplexDiagonalization()) {
            return true;
        }
        return false;
    }

    @Override
    protected int[] getVisibleStates() {
        if (epochQ != null) {
            // getQValue() is null for an epoch Q: look at its matrices instead
            if (epochQ.getGenerator() instanceof EpochRateMatrix epochRateMatrix &&
                    epochRateMatrix.getQ().getGenerator() instanceof ArrayFunction<?> array)
                for (Value<?> q : array.getValues())
                    if (q != null && q.getGenerator() instanceof HiddenStateModel)
                        throw new UnsupportedOperationException("Hidden-state rate matrices (e.g. covarion) are not supported in " +
                                EpochRateMatrix.class.getSimpleName() + " yet !");
            return null;
        }
        return getQValue().getGenerator() instanceof HiddenStateModel h ? h.visibleStates() : null;
    }

    @Override
    public SortedMap<String, Value> getParams() {
        SortedMap<String, Value> map = new TreeMap<>();
        map.put(AbstractPhyloCTMC.treeParamName, tree);
        if (clockRate != null) map.put(AbstractPhyloCTMC.muParamName, clockRate);
        if (freq != null) map.put(AbstractPhyloCTMC.rootFreqParamName, freq);
        map.put(QParamName, epochQ != null ? epochQ : Q);
        if (siteRates != null) map.put(siteRatesParamName, siteRates);
        if (branchRates != null) map.put(AbstractPhyloCTMC.branchRatesParamName, branchRates);
        if (L != null) map.put(AbstractPhyloCTMC.LParamName, L);
        if (dataType != null) map.put(AbstractPhyloCTMC.dataTypeParamName, dataType);
        if (rootSeq != null) map.put(AbstractPhyloCTMC.rootSeqParamName, rootSeq);
        return map;
    }

    @Override
    public void setParam(String paramName, Value value) {
        if (paramName.equals(AbstractPhyloCTMC.treeParamName)) tree = value;
        else if (paramName.equals(AbstractPhyloCTMC.muParamName)) clockRate = value;
        else if (paramName.equals(AbstractPhyloCTMC.rootFreqParamName)) freq = value;
        else if (paramName.equals(QParamName)) {
            if (value.value() instanceof EpochRateModel) {
                epochQ = value;
                Q = null;
            } else {
                Q = value;
                epochQ = null;
            }
        }
        else if (paramName.equals(siteRatesParamName)) siteRates = value;
        else if (paramName.equals(AbstractPhyloCTMC.branchRatesParamName)) branchRates = value;
        else if (paramName.equals(AbstractPhyloCTMC.LParamName)) L = value;
            //        else if (paramName.equals(stateNamesParamName)) stateNames = value;
        else if (paramName.equals(AbstractPhyloCTMC.dataTypeParamName)) dataType = value;
        else if (paramName.equals(AbstractPhyloCTMC.rootSeqParamName)) rootSeq = value;
        else throw new RuntimeException("Unrecognised parameter name: " + paramName);
    }

    // use default setup()

    @GeneratorInfo(name = "PhyloCTMC", verbClause = "is assumed to have evolved under",
            narrativeName = "phylogenetic continuous time Markov process",
            category = GeneratorCategory.PHYLO_LIKELIHOOD, examples = {"gtrGammaCoalescent.lphy", "errorModel1.lphy"},
            description = "The phylogenetic continuous-time Markov chain distribution. A sequence is simulated for every leaf node, and every direct ancestor node with an id." +
                    "(The sampling distribution that the phylogenetic likelihood is derived from.)")
    public RandomVariable<Alignment> sample() {
        setup();

        // default to nuc
        SequenceType dt = SequenceType.NUCLEOTIDE;

        if (dataType != null) dt = dataType.value();

        int length = getSiteCount();
        Alignment a = new SimpleAlignment(idMap, length, dt);

        double mu = (this.clockRate == null) ? 1.0 : ValueUtils.doubleValue(clockRate);

        for (int i = 0; i < length; i++) {
            if (rootSeq != null) {
                // use simulated or user specified root sequence
                int rootState = rootSeq.value().getState(0, i); // root taxon is 0
                traverseTree(tree.value().getRoot(), rootState, a, i, transProb, mu,
                        (siteRates == null) ? 1.0 : siteRates.value()[i]);
            } else {
                int rootState = Categorical.sample(rootFreqs.value(), random);
                traverseTree(tree.value().getRoot(), rootState, a, i, transProb, mu,
                        (siteRates == null) ? 1.0 : siteRates.value()[i]);
            }

        }

        return new RandomVariable<>("D", a, this);
    }

    public Value<Double[]> getSiteRates() {
        return siteRates;
    }

    /** @return the rate matrix Q, or null if Q is an epoch rate model (see {@link #getEpochQValue()}) */
    public Value<Double[][]> getQValue() {
        return Q;
    }

    /** @return the epoch rate model given as Q, or null if Q is a single rate matrix */
    public Value<EpochRateModel> getEpochQValue() {
        return epochQ;
    }

    /** epoch rate model: the transition probabilities depend on the ages of the branch ends, not only its length */
    @Override
    protected void getBranchTransitionProbabilities(TimeTreeNode parent, TimeTreeNode child, double branchLength, double[][] transProb) {
        if (epochQ == null) {
            super.getBranchTransitionProbabilities(parent, child, branchLength, transProb);
            return;
        }
        double duration = parent.getAge() - child.getAge();
        // branchLength = rate * duration, the rate being the product of clock, site and branch rates
        double rate = duration > 0 ? branchLength / duration : 0.0;
        epochQ.value().getBranchTransitionProbabilities(parent.getAge(), child.getAge(), rate, transProb);
    }

}
