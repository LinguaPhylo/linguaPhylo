package lphy.base.evolution.birthdeath;

import lphy.base.evolution.tree.TimeTree;
import lphy.base.evolution.tree.TimeTreeNode;
import lphy.core.io.UserDir;
import lphy.core.model.Value;
import lphy.core.parser.REPL;
import lphy.core.simulator.RandomUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BirthDeathSerial conditions a tree on its root age and on the ages of its tips. With a root older than every
 * tip, sampling must always give a valid tree (#599). Tip ages can be given as ages=[...] or through taxa=...,
 * as in tutorials/h5n1BDSS.lphy.
 */
class BirthDeathSerialSamplingTreeTest {

    private static final String WD = System.getProperty("user.dir");

    // tip ages 0 to 9, given with ages=
    private static final String AGES = "[0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0]";

    @AfterEach
    void restoreUserDir() {
        UserDir.setUserDir(WD);
    }

    /**
     * Many seeds and valid root ages, including just above the oldest tip: sampling must never fail, and every
     * tree must have the requested root age, the given tip ages, and parents older than their children.
     */
    @ParameterizedTest(name = "rootAge = {0}")
    @ValueSource(doubles = {9.001, 9.1, 10.0, 20.0, 100.0})
    void validRootAgeAlwaysGivesAValidTree(double rootAge) {
        double[] ages = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9};
        for (long seed = 1; seed <= 200; seed++) {
            RandomUtils.setSeed(seed);
            TimeTree tree = sampleWithAges(rootAge);
            String where = "seed " + seed + ", rootAge " + rootAge;
            assertEquals(rootAge, tree.getRoot().getAge(), 1e-12, where);
            assertEquals(ages.length, tree.n(), where);
            for (TimeTreeNode node : tree.getNodes()) {
                if (node.isLeaf())
                    assertEquals(ages[Integer.parseInt(node.getId())], node.getAge(), 1e-12, where + ", tip " + node.getId());
                else
                    for (TimeTreeNode child : node.getChildren())
                        assertTrue(node.getAge() > child.getAge(), where + ": a parent is not older than its child");
            }
        }
    }

    /** The same with the H5N1 taxa, as in tutorials/h5n1BDSS.lphy, with root ages from just above 9 years. */
    @ParameterizedTest(name = "rootAge = {0}")
    @ValueSource(doubles = {9.5, 10.0, 50.0})
    void validRootAgeWithTaxaAlwaysGivesAValidTree(double rootAge) {
        Map<String, Double> tipAges = null;
        for (long seed = 1; seed <= 50; seed++) {
            RandomUtils.setSeed(seed);
            TimeTree tree = sampleWithH5N1Taxa(rootAge);
            String where = "seed " + seed + ", rootAge " + rootAge;
            assertEquals(rootAge, tree.getRoot().getAge(), 1e-12, where);
            Map<String, Double> ages = new HashMap<>();
            for (TimeTreeNode node : tree.getNodes()) {
                if (node.isLeaf()) ages.put(node.getId(), node.getAge());
                else
                    for (TimeTreeNode child : node.getChildren())
                        assertTrue(node.getAge() > child.getAge(), where + ": a parent is not older than its child");
            }
            if (tipAges == null) tipAges = ages;
            else assertEquals(tipAges, ages, where + ": tip ages changed between trees");
        }
    }

    // ---------------------------------------------------------------- helpers

    private static TimeTree sampleWithAges(double rootAge) {
        REPL repl = new REPL();
        repl.parse("ψ ~ BirthDeathSerial(lambda=1.0, mu=0.5, rho=0.1, psi=1.0, rootAge=" + rootAge + ", ages=" + AGES + ");");
        return tree(repl);
    }

    private static TimeTree sampleWithH5N1Taxa(double rootAge) {
        UserDir.setUserDir(Paths.get(WD, "..", "tutorials").toString());
        REPL repl = new REPL();
        repl.parse("D = readNexus(file=\"data/H5N1.nex\", options={ageDirection=\"forward\", ageRegex=\"_(\\d+)$\"});");
        repl.parse("ψ ~ BirthDeathSerial(lambda=1.0, mu=0.5, rho=0.1, psi=1.0, rootAge=" + rootAge + ", taxa=D.taxa());");
        return tree(repl);
    }

    @SuppressWarnings("unchecked")
    private static TimeTree tree(REPL repl) {
        return ((Value<TimeTree>) repl.getModelDictionary().get("ψ")).value();
    }
}
