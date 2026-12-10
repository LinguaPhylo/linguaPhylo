package lphy.base.evolution.substitutionmodel;

import lphy.core.model.DeterministicFunction;
import lphy.core.model.Value;
import lphy.core.model.annotation.GeneratorCategory;
import lphy.core.model.annotation.GeneratorInfo;
import lphy.core.model.annotation.ParameterInfo;

/**
 * K instantaneous rate matrices that switch through time (epochs), given to a PhyloCTMC as its Q:
 * <pre>
 * Q_epoch = epochRateMatrix(Q=[Q_summer, Q_winter], epochAges=[0.5, 1.0, 1.5]);
 * D ~ PhyloCTMC(tree=ψ, Q=Q_epoch, L=1, ...);
 * </pre>
 * The same model as beastlabs EpochSubstitutionModel.
 */
public class EpochRateMatrix extends DeterministicFunction<EpochRateModel> {

    public static final String QParamName = "Q";
    public static final String epochAgesParamName = "epochAges";
    public static final String modelIndexParamName = "modelIndex";
    public static final String epochRatesParamName = "epochRates";
    public static final String relativeRatesParamName = "relativeRates";

    public EpochRateMatrix(@ParameterInfo(name = QParamName, narrativeName = "instantaneous rate matrices", description = "an array of K instantaneous rate matrices of the same dimension, e.g. [Q_summer, Q_winter]. Epoch k uses Q[modelIndex[k]].") Value<Double[][][]> Q,
                           @ParameterInfo(name = epochAgesParamName, narrativeName = "epoch boundaries", description = "the ages (before present, strictly increasing, > 0) at which the rate matrix switches. n boundaries give n+1 epochs.") Value<Number[]> epochAges,
                           @ParameterInfo(name = modelIndexParamName, description = "for each of the n+1 epochs (youngest first), the index (0 to K-1) of the matrix in Q it uses. Defaults to cycling 0, 1, ..., K-1, 0, 1, ... (Q[0] for the youngest epoch).", optional = true) Value<Integer[]> modelIndex,
                           @ParameterInfo(name = epochRatesParamName, description = "for each of the n+1 epochs (youngest first), a rate multiplier. Defaults to 1.0.", optional = true) Value<Number[]> epochRates,
                           @ParameterInfo(name = relativeRatesParamName, description = "the rates of Q[1], ..., Q[K-1] relative to Q[0] (the reference, rate 1): K-1 values, " +
                                   "relativeRates[j-1] applies to every epoch that uses Q[j], on top of " + epochRatesParamName +
                                   ". Same meaning as relativeRates of beastlabs EpochSubstitutionModel. Defaults to 1.0.", optional = true) Value<Number[]> relativeRates) {
        setParam(QParamName, Q);
        setParam(epochAgesParamName, epochAges);
        if (modelIndex != null) setParam(modelIndexParamName, modelIndex);
        if (epochRates != null) setParam(epochRatesParamName, epochRates);
        if (relativeRates != null) setParam(relativeRatesParamName, relativeRates);
        checkCompatibilities();
    }

    private void checkCompatibilities() {
        Double[][][] qs = getQ().value();
        if (qs == null || qs.length < 1)
            throw new IllegalArgumentException(QParamName + " must contain at least one rate matrix!");
        for (int j = 0; j < qs.length; j++) {
            if (qs[j] == null)
                throw new IllegalArgumentException(QParamName + "[" + j + "] is null!");
            if (qs[j].length != qs[0].length)
                throw new IllegalArgumentException("All matrices in " + QParamName + " must have the same dimension, but " +
                        QParamName + "[0] has " + qs[0].length + " states and " + QParamName + "[" + j + "] has " + qs[j].length + "!");
        }
        int numQ = qs.length;

        Number[] ages = getEpochAges().value();
        for (int i = 0; i < ages.length; i++) {
            double a = ages[i].doubleValue();
            if (a <= 0)
                throw new IllegalArgumentException(epochAgesParamName + " must be > 0, but " + epochAgesParamName + "[" + i + "] = " + a);
            if (i > 0 && a <= ages[i - 1].doubleValue())
                throw new IllegalArgumentException(epochAgesParamName + " must be strictly increasing!");
        }
        int numEpochs = ages.length + 1;

        Value<Integer[]> modelIndex = getModelIndex();
        if (modelIndex != null) {
            Integer[] idx = modelIndex.value();
            if (idx.length != numEpochs)
                throw new IllegalArgumentException(modelIndexParamName + " must have one entry per epoch (" + numEpochs +
                        " = " + epochAgesParamName + " length + 1), but has " + idx.length + "!");
            for (Integer i : idx) {
                if (i == null || i < 0 || i >= numQ)
                    throw new IllegalArgumentException(modelIndexParamName + " values must be in 0.." + (numQ - 1) +
                            " (the index of a matrix in " + QParamName + "), but got " + i + "!");
            }
        }

        Value<Number[]> epochRates = getEpochRates();
        if (epochRates != null && epochRates.value().length != numEpochs)
            throw new IllegalArgumentException(epochRatesParamName + " must have one entry per epoch (" + numEpochs + "), but has " +
                    epochRates.value().length + "!");

        Value<Number[]> relativeRates = getRelativeRates();
        if (relativeRates != null) {
            Number[] rr = relativeRates.value();
            if (rr.length != numQ - 1)
                throw new IllegalArgumentException(relativeRatesParamName + " must have " + (numQ - 1) + " entries (the rates of " +
                        QParamName + "[1.." + (numQ - 1) + "] relative to " + QParamName + "[0]), but has " + rr.length + "!");
            for (Number r : rr) {
                if (!(r.doubleValue() > 0))
                    throw new IllegalArgumentException(relativeRatesParamName + " must be > 0, but got " + r + "!");
            }
        }
    }

    @GeneratorInfo(name = "epochRateMatrix", verbClause = "is", narrativeName = "epoch rate matrix",
            category = GeneratorCategory.RATE_MATRIX,
            description = "K instantaneous rate matrices that switch at given ages (epochs), for the Q of a PhyloCTMC. " +
                    "Along a branch the transition probability is the product of the per-epoch transition probabilities. " +
                    "The same model as beastlabs EpochSubstitutionModel.")
    public Value<EpochRateModel> apply() {
        checkCompatibilities();
        Double[][][] qs = getQ().value();
        Number[] ages = getEpochAges().value();
        int numEpochs = ages.length + 1;

        double[] boundaries = new double[ages.length];
        for (int i = 0; i < ages.length; i++) boundaries[i] = ages[i].doubleValue();

        Integer[] idx = getModelIndex() == null ? null : getModelIndex().value();
        Number[] epochRates = getEpochRates() == null ? null : getEpochRates().value();
        Number[] relativeRates = getRelativeRates() == null ? null : getRelativeRates().value();
        int[] modelIndex = new int[numEpochs];
        double[] epochRate = new double[numEpochs];
        for (int k = 0; k < numEpochs; k++) {
            modelIndex[k] = (idx == null) ? k % qs.length : idx[k];
            epochRate[k] = (epochRates == null) ? 1.0 : epochRates[k].doubleValue();
            if (relativeRates != null && modelIndex[k] > 0)
                epochRate[k] *= relativeRates[modelIndex[k] - 1].doubleValue();
        }
        return new Value<>(null, new EpochRateModel(qs, boundaries, modelIndex, epochRate), this);
    }

    public Value<Double[][][]> getQ() {
        return getParams().get(QParamName);
    }

    public Value<Number[]> getEpochAges() {
        return getParams().get(epochAgesParamName);
    }

    public Value<Integer[]> getModelIndex() {
        return getParams().get(modelIndexParamName);
    }

    public Value<Number[]> getEpochRates() {
        return getParams().get(epochRatesParamName);
    }

    public Value<Number[]> getRelativeRates() {
        return getParams().get(relativeRatesParamName);
    }
}
