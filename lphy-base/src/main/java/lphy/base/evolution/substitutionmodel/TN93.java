package lphy.base.evolution.substitutionmodel;

import lphy.core.model.Value;
import lphy.core.model.ValueUtils;
import lphy.core.model.annotation.Citation;
import lphy.core.model.annotation.GeneratorCategory;
import lphy.core.model.annotation.GeneratorInfo;
import lphy.core.model.annotation.ParameterInfo;
import lphy.core.model.datatype.DoubleArray2DValue;

/**
 * TN93: AC = AT = CG = GT, AG and CT differ, unequal base frequencies:
 * 5 free parameters (kappa1, kappa2 and 3 base frequencies)
 * @author Alexei Drummond
 */
@Citation(value="Tamura K,  Nei M. Estimation of the number of nucleotide substitutions " +
        "in the control region of mitochondrial DNA in humans and chimpanzees, " +
        "Mol Biol Evol, 1993, vol. 10 (pg. 512-526)",
        title = "Estimation of the number of nucleotide substitutions " +
                "in the control region of mitochondrial DNA in humans and chimpanzees",
        year = 1993,
        authors = {"Tamura", "Nei"},
        DOI="https://doi.org/10.1093/oxfordjournals.molbev.a040023")
public class TN93 extends RateMatrix {

    public static final String kappa1ParamName = "kappa1";
    public static final String kappa2ParamName = "kappa2";
    protected static final String freqParamName = SubstModelParamNames.FreqParamName;

    public TN93(@ParameterInfo(name = kappa1ParamName, narrativeName = "purine transition bias",
                        description = "the rate of A<->G (purine) transitions, relative to transversions.") Value<Number> kappa1,
                @ParameterInfo(name = kappa2ParamName, narrativeName = "pyrimidine transition bias",
                        description = "the rate of C<->T (pyrimidine) transitions, relative to transversions.") Value<Number> kappa2,
                @ParameterInfo(name = freqParamName, narrativeName = "base frequency vector",
                        description = "the base frequencies.") Value<Double[]> freq,
                @ParameterInfo(name = RateMatrix.meanRateParamName, narrativeName = "rate",
                        description = "the total rate of substitution per unit time. Default 1.0.", optional = true) Value<Number> meanRate) {

        super(meanRate);
        setParam(kappa1ParamName, kappa1);
        setParam(kappa2ParamName, kappa2);
        setParam(freqParamName, freq);
    }


    @GeneratorInfo(name = "tn93", verbClause = "is", narrativeName = "TN93 model",
            category = GeneratorCategory.RATE_MATRIX, examples = {"tn93Coalescent.lphy"},
            description = "The TN93 instantaneous rate matrix. Takes two transition biases, kappa1 (A<->G) and " +
                    "kappa2 (C<->T), and base frequencies (and optionally a total rate), " +
                    "and produces a Tamura-Nei 1993 rate matrix.")
    public Value<Double[][]> apply() {
        double kappa1 = ValueUtils.doubleValue(getKappa1());
        double kappa2 = ValueUtils.doubleValue(getKappa2());
        Double[] freq = getFreq().value();
        return new DoubleArray2DValue(tn93(kappa1, kappa2, freq), this);
    }

    private Double[][] tn93(double kappa1, double kappa2, Double[] freqs) {

        int numStates = 4;

        // states in order A, C, G, T
        Double[][] Q = {
                {0.0, freqs[1], freqs[2] * kappa1, freqs[3]},
                {freqs[0], 0.0, freqs[2], freqs[3] * kappa2},
                {freqs[0] * kappa1, freqs[1], 0.0, freqs[3]},
                {freqs[0], freqs[1] * kappa2, freqs[2], 0.0}
        };

        for (int i = 0; i < numStates; i++) {
            double totalRate = 0.0;
            for (int j = 0; j < numStates; j++) {
                if (i != j) totalRate += Q[i][j];
            }
            Q[i][i] = -totalRate;
        }

        normalize(freqs, Q, totalRateDefault1());

        return Q;
    }

    public Value<Number> getKappa1() {
        return getParams().get(kappa1ParamName);
    }

    public Value<Number> getKappa2() {
        return getParams().get(kappa2ParamName);
    }

    public Value<Double[]> getFreq() {
        return getParams().get(freqParamName);
    }

}
