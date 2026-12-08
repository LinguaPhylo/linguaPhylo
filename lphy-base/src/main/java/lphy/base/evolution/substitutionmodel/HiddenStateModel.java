package lphy.base.evolution.substitutionmodel;

/**
 * A rate matrix whose states are hidden refinements of visible ones, e.g. covarion.
 */
public interface HiddenStateModel {
    /**
     * @return visibleStates()[s] is the state written to the alignment for state s of Q.
     */
    int[] visibleStates();
}
