package lphy.phylospec.convert;

import lphy.base.distribution.Bernoulli;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.phylospec.convert.PhyloSpecNames.Kind;
import lphy.phylospec.convert.PhyloSpecNames.LPhyGenerator;
import org.junit.jupiter.api.Test;
import org.phylospec.tiling.errors.TileApplicationError;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * How {@link PhyloSpecToLPhy#construct} chooses among the LPhy generators mapped to one PhyloSpec name
 * when the argument types fit some of them but not others (#587).
 * <p>
 * PhyloSpec's type checker rejects every such script before conversion, and no PhyloSpec name maps to
 * two LPhy generators yet, so these tests call construct directly with a hand-built name index.
 * LPhy's Geometric takes {@code p} as a Double, Bernoulli as any Number: a named Integer fits only Bernoulli.
 * (An integer literal would fit both, since it is read as the equal Double where a Double is expected, #594;
 * a named value is not converted.)
 */
class CandidateGeneratorsTest {

    private static final LPhyGenerator GEOMETRIC =
            new LPhyGenerator("Geometric", Kind.DISTRIBUTION, Map.of("chance", "p"));
    private static final LPhyGenerator BERNOULLI =
            new LPhyGenerator("Bernoulli", Kind.DISTRIBUTION, Map.of("chance", "p"));

    private static Object construct(List<LPhyGenerator> candidates, Object chance) {
        PhyloSpecNames names = PhyloSpecNames.of(Map.of("Chance", candidates));
        PhyloSpecToLPhy converter = new PhyloSpecToLPhy(new REPL(), null, null, names);
        Map<String, Value> arguments = new LinkedHashMap<>();
        arguments.put("chance", new Value<>("c", chance)); // named, so an Integer is not read as a Double
        return converter.construct(null, "Chance", arguments);
    }

    @Test
    void typeMismatchFallsThroughToTheNextGenerator() {
        Object distribution = construct(List.of(GEOMETRIC, BERNOULLI), 1);
        assertInstanceOf(Bernoulli.class, distribution);
    }

    @Test
    void typeMismatchIsNamedInTheHint() {
        TileApplicationError e = assertThrows(TileApplicationError.class,
                () -> construct(List.of(GEOMETRIC), 1));
        String hint = e.toError(null).hint();
        assertTrue(hint.contains("Geometric: the argument types do not match (p: Integer)"), hint);
    }

    @Test
    void failingConstructorIsNamedInTheHint() {
        // p = 1.5 fits Geometric's Double, but its constructor rejects a probability above 1
        TileApplicationError e = assertThrows(TileApplicationError.class,
                () -> construct(List.of(GEOMETRIC), 1.5));
        String hint = e.toError(null).hint();
        assertTrue(hint.contains("Geometric: the constructor failed with these arguments"), hint);
    }

    @Test
    void otherExceptionsKeepTheirOwnMessage() {
        Map<String, Value> arguments = Map.of("p", new Value<>(null, 1));
        assertEquals("the argument types do not match (p: Integer)", PhyloSpecToLPhy.whyRejected(
                new RuntimeException("ERROR! No match in 'Geometric' constructor arguments"), arguments));
        assertEquals("IllegalArgumentException: argument type mismatch", PhyloSpecToLPhy.whyRejected(
                new IllegalArgumentException("argument type mismatch"), arguments));
        assertEquals("NullPointerException", PhyloSpecToLPhy.whyRejected(new NullPointerException(), arguments));
    }
}
