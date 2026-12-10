package lphy.base.spi;

import lphy.base.bmodeltest.BModelSetFunction;
import lphy.base.bmodeltest.NucleotideModel;
import lphy.base.bmodeltest.bSiteModelFunction;
import lphy.base.bmodeltest.bSiteRates;
import lphy.base.distribution.*;
import lphy.base.evolution.DateToAge;
import lphy.base.evolution.SNPSampler;
import lphy.base.evolution.alignment.ErrorModel;
import lphy.base.evolution.alignment.Sequence;
import lphy.base.evolution.birthdeath.*;
import lphy.base.evolution.branchrate.LocalBranchRates;
import lphy.base.evolution.branchrate.LocalClock;
import lphy.base.evolution.coalescent.*;
import lphy.base.evolution.coalescent.populationmodel.*;
import lphy.base.evolution.continuous.*;
import lphy.base.evolution.likelihood.EpochPhyloCTMC;
import lphy.base.evolution.likelihood.MixturePhyloCTMC;
import lphy.base.evolution.likelihood.PhyloCTMC;
import lphy.base.evolution.likelihood.PhyloCTMCSiteModel;
import lphy.base.evolution.substitutionmodel.*;
import lphy.base.evolution.tree.*;
import lphy.base.function.*;
import lphy.base.function.alignment.*;
import lphy.base.function.datatype.AminoAcidsFunction;
import lphy.base.function.datatype.BinaryDatatypeFunction;
import lphy.base.function.datatype.NucleotidesFunction;
import lphy.base.function.datatype.StandardDatatypeFunction;
import lphy.base.function.io.*;
import lphy.base.function.taxa.*;
import lphy.base.function.tree.*;
import lphy.core.model.BasicFunction;
import lphy.core.model.GenerativeDistribution;
import lphy.core.spi.LPhyCoreImpl;

import java.util.Arrays;
import java.util.List;

/**
 * The "Container" provider class that implements SPI
 * which include a list of {@link GenerativeDistribution}, {@link BasicFunction} to extend.
 * It requires a public no-args constructor.
 * @author Walter Xie
 */
public class LPhyBaseImpl extends LPhyCoreImpl { //implements LPhyExtension {

    @Override
    public List<Class<? extends GenerativeDistribution>> declareDistributions() {
        return Arrays.asList(
                // probability distribution
                Bernoulli.class, BernoulliMulti.class, Beta.class, Binomial.class, Categorical.class, Cauchy.class, Dirichlet.class,
                DiscretizedGamma.class, Exp.class, Gamma.class, Geometric.class, InverseGamma.class, LogNormal.class,
                NegativeBinomial.class, Normal.class, NormalGamma.class, Poisson.class,
                Uniform.class, UniformDiscrete.class, Weibull.class, WeightedDirichlet.class,
                DirichletMultinomial.class,
                Multinomial.class, // seem to fix #502 by adding @GeneratorInfo
                // clock model
                UCLNMean1.class, // => Beast ORC package
                // tree distribution
                Yule.class, CalibratedYule.class, BirthDeathTree.class, FullBirthDeathTree.class, BirthDeathTreeDT.class,
                BirthDeathSamplingTree.class, BirthDeathSamplingTreeDT.class, BirthDeathSerialSamplingTree.class,
                FossilBirthDeathTree.class, FossilBirthDeathTreeDT.class,
                SimFBDAge.class, SimFBDAgeDT.class,
                // SimBDReverse, RhoSampleTree and SimFossilsPoisson are internal building blocks
                // used by composition (e.g. inside FossilBirthDeath / BirthDeath); not script-callable.
                SerialCoalescent.class, StructuredCoalescent.class, StructuredCoalescentRateShifts.class,
                StructuredCoalescentSkyline.class,
                MultispeciesCoalescent.class,
                SubsampledTree.class, PopulationFunctionCoalescent.class,
                SampleBranch.class,
                // skyline
                SkylineCoalescent.class, BICEPS.class, ExpMarkovChain.class, GaussianRandomWalk.class, RandomComposition.class,
                // alignment
                Sequence.class, ErrorModel.class, MissingSites.class,
                // others
                RandomBooleanArray.class, Sample.class, SNPSampler.class, LeafCalibrations.class,
                // phylogenetic distribution
                PhyloBrownian.class, PhyloMultivariateBrownian.class, PhyloOU.class,
                // SparsePhyloCTMC.class,
                AutoCorrelatedLogRates.class, MixturePhyloCTMC.class,
                PhyloCTMC.class, EpochPhyloCTMC.class, PhyloCTMCSiteModel.class, bSiteRates.class,
                // general linear model
                GeneralLinearModel.class,
                // indicator prior
                PoissonIndicators.class);
    }

    @Override
    public List<Class<? extends BasicFunction>> declareFunctions() {
        return Arrays.asList(ARange.class, ArgI.class,
                // Substitution models
                JukesCantor.class, K80.class, F81.class, HKY.class, TN93.class, GTR.class,
                GeneralTimeReversible.class, LewisMK.class, BinaryCovarion.class,
                // Empirical amino acid models
                WAG.class, LG.class, JTT.class, Dayhoff.class, DCMut.class,
                Blosum62.class, VT.class, CpREV.class, MtREV.class, MtMam.class,
                MtArt.class, RtREV.class, FLU.class, HIVb.class, HIVw.class,
                Obama.class,
                BModelSetFunction.class, bSiteModelFunction.class, NucleotideModel.class,

                // Data types
                BinaryDatatypeFunction.class, NucleotidesFunction.class, StandardDatatypeFunction.class,
                AminoAcidsFunction.class,
                // Taxa
                CreateTaxa.class, ExtantTaxa.class, NCharFunction.class, NTaxaFunction.class, TaxaFunction.class,
                DateToAge.class,
                // Alignment
                SelectSitesByMissingFraction.class, RemoveTaxa.class, Distance.class,
                VariableSites.class, InvariableSites.class, InformativeSites.class, CopySites.class,
                ExtractAlignment.class,
                // Tree
                LocalBranchRates.class, LocalClock.class,
                ExtantTree.class, PruneTree.class, InternalNodesID.class,
                SubstituteClade.class, MRCA.class, LabelClade.class, //NodeCount.class, TreeLength.class,
                // Matrix
                BinaryRateMatrix.class, MigrationMatrix.class, MigrationCount.class, Cbind.class,
                // IO
                Newick.class, ReadNexus.class, ReadFasta.class, ReadDelim.class, WriteFasta.class,
                ReadTrees.class, ExtractTrait.class, SpeciesTaxa.class, ReadMpileup.class,
                toDesignMatrix.class,
                // Math
                SumBoolean.class, SumRows.class, SumCols.class, Sum2dArray.class, Sum.class, Difference.class, Union.class,// Product.class,
                // Set Op
                Intersect.class,
                // cast
                ToDouble.class,
                // Utils
                Length.class, Unique.class, Sort.class, IfElse.class, //ConcatStr.class,
                Get.class, Select.class, Split.class, ParseInt.class, Rep.class, RepArray.class,  //Copy.class,
                ConcatArray.class, Concat2Str.class,
                // Population function
                SVSPopulationFunction.class,
                GompertzPopulationFunction_f0.class,
                GompertzPopulationFunction_t50.class, ExponentialPopulationFunction.class,
                LogisticPopulationFunction.class, ConstantPopulationFunction.class,
                Cons_Exp_ConsPopulationFunction.class, ExpansionPopulationFunction.class,
                AutoCorrelatedClock.class,
                // general linear function
                GeneralLinearFunction.class,
                // rate shift times
                RateShiftTimes.class
                );

    }

    /**
     * Required by ServiceLoader.
     */
    public LPhyBaseImpl() {
        //TODO do something here, e.g. print package or classes info ?
    }


//    @Override
//    public void register() {
//
//    }
//
//    @Override
//    public Map<String, Set<Class<?>>> getDistributions() {
//        return null;
//    }
//
//    @Override
//    public Map<String, Set<Class<?>>> getFunctions() {
//        return null;
//    }
//
//    @Override
//    public TreeSet<Class<?>> getTypes() {
//        return null;
//    }

    public String getExtensionName() {
        return "LPhy standard library";
    }
}
