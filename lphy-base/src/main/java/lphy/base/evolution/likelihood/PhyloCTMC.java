package lphy.base.evolution.likelihood;

import jebl.evolution.sequences.SequenceType;
import lphy.base.distribution.Categorical;
import lphy.base.evolution.alignment.Alignment;
import lphy.base.evolution.alignment.SimpleAlignment;
import lphy.base.evolution.substitutionmodel.RateMatrix;
import lphy.base.evolution.tree.TimeTree;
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
    Value<Double[]> siteRates;
    Value<Alignment> rootSeq;
    Value<String> ascertainment;

    public static final String QParamName = "Q";
    public static final String siteRatesParamName = "siteRates";
    public static final String ascertainmentParamName = "ascertainment";
    // all-0 sites are unobserved, e.g. cognate absence
    public static final String ASC_ABSENT = "absent";
    // all constant sites are unobserved, e.g. Lewis Mkv
    public static final String ASC_VARIABLE = "variable";
    private static final int MAX_ASC_ATTEMPTS = 10000;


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
                     @ParameterInfo(name = AbstractPhyloCTMC.rootSeqParamName, narrativeName="root sequence", description = "root sequence, defaults to root sequence generated from equilibrium frequencies.", optional = true) Value<Alignment> rootSeq,
                     @ParameterInfo(name = ascertainmentParamName, description = "ascertainment correction: \"" + ASC_ABSENT +
                             "\" if all-0 sites are unobservable (e.g. cognate data), \"" + ASC_VARIABLE +
                             "\" if all constant sites are unobservable (e.g. Lewis Mkv). Sites are simulated conditional on being observable.",
                             optional = true) Value<String> ascertainment) {

        super(tree, mu, rootFreq, branchRates, L, dataType);
        this.Q = Q;
        this.siteRates = siteRates;
        this.ascertainment = ascertainment;

        if (rootSeq != null) {
            this.rootSeq = rootSeq;
        }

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
        String asc = getAscertainment();
        if (asc != null && !asc.equals(ASC_ABSENT) && !asc.equals(ASC_VARIABLE))
            throw new IllegalArgumentException(ascertainmentParamName + " must be \"" + ASC_ABSENT +
                    "\" or \"" + ASC_VARIABLE + "\", but was \"" + asc + "\"");
    }

    @Override
    protected int getSiteCount() {
        if (L != null) return L.value();
        if (siteRates != null) return siteRates.value().length;
        throw new RuntimeException("One of " + AbstractPhyloCTMC.LParamName + " or " + siteRatesParamName + " must be specified.");
    }

    @Override
    protected Double[][] getQ() {
        return Objects.requireNonNull(Q).value();
    }

    @Override
    protected boolean canReturnComplexDiagonalization() {
        // check whether Q matrix will require complex eigensystems
        Generator generator = getQValue().getGenerator();
        if (generator instanceof RateMatrix rateMatrix && rateMatrix.canReturnComplexDiagonalization()) {
            return true;
        }
        return false;
    }

    @Override
    public SortedMap<String, Value> getParams() {
        SortedMap<String, Value> map = new TreeMap<>();
        map.put(AbstractPhyloCTMC.treeParamName, tree);
        if (clockRate != null) map.put(AbstractPhyloCTMC.muParamName, clockRate);
        if (freq != null) map.put(AbstractPhyloCTMC.rootFreqParamName, freq);
        map.put(QParamName, Q);
        if (siteRates != null) map.put(siteRatesParamName, siteRates);
        if (branchRates != null) map.put(AbstractPhyloCTMC.branchRatesParamName, branchRates);
        if (L != null) map.put(AbstractPhyloCTMC.LParamName, L);
        if (dataType != null) map.put(AbstractPhyloCTMC.dataTypeParamName, dataType);
        if (rootSeq != null) map.put(AbstractPhyloCTMC.rootSeqParamName, rootSeq);
        if (ascertainment != null) map.put(ascertainmentParamName, ascertainment);
        return map;
    }

    @Override
    public void setParam(String paramName, Value value) {
        if (paramName.equals(AbstractPhyloCTMC.treeParamName)) tree = value;
        else if (paramName.equals(AbstractPhyloCTMC.muParamName)) clockRate = value;
        else if (paramName.equals(AbstractPhyloCTMC.rootFreqParamName)) freq = value;
        else if (paramName.equals(QParamName)) Q = value;
        else if (paramName.equals(siteRatesParamName)) siteRates = value;
        else if (paramName.equals(AbstractPhyloCTMC.branchRatesParamName)) branchRates = value;
        else if (paramName.equals(AbstractPhyloCTMC.LParamName)) L = value;
            //        else if (paramName.equals(stateNamesParamName)) stateNames = value;
        else if (paramName.equals(AbstractPhyloCTMC.dataTypeParamName)) dataType = value;
        else if (paramName.equals(AbstractPhyloCTMC.rootSeqParamName)) rootSeq = value;
        else if (paramName.equals(ascertainmentParamName)) ascertainment = value;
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

        String asc = getAscertainment();
        for (int i = 0; i < length; i++) {
            int attempts = 0;
            // rejection sampling: redraw the site until it is observable
            do {
                if (++attempts > MAX_ASC_ATTEMPTS)
                    throw new RuntimeException("Failed to simulate an observable site under " + ascertainmentParamName +
                            "=\"" + asc + "\" after " + MAX_ASC_ATTEMPTS + " attempts. The tree or rates may be too small.");
                // use simulated or user specified root sequence (root taxon is 0)
                int rootState = rootSeq != null ? rootSeq.value().getState(0, i) :
                        Categorical.sample(rootFreqs.value(), random);
                traverseTree(tree.value().getRoot(), rootState, a, i, transProb, mu,
                        (siteRates == null) ? 1.0 : siteRates.value()[i]);
            } while (isUnobservable(a, i, asc));
        }

        return new RandomVariable<>("D", a, this);
    }

    // true if site is a pattern excluded by the ascertainment scheme
    static boolean isUnobservable(Alignment a, int site, String asc) {
        if (asc == null) return false;
        int first = a.getState(0, site);
        if (asc.equals(ASC_ABSENT) && first != 0) return false;
        for (int t = 1; t < a.ntaxa(); t++)
            if (a.getState(t, site) != first) return false;
        return true;
    }

    public String getAscertainment() {
        return ascertainment == null ? null : ascertainment.value();
    }

    public Value<Double[]> getSiteRates() {
        return siteRates;
    }

    public Value<Double[][]> getQValue() {
        return Q;
    }

}
