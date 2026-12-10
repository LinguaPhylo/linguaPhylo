package lphy.core.vectorization.array;

import lphy.core.model.Value;
import lphy.core.model.annotation.GeneratorInfo;

/**
 * An array of 2d double arrays, e.g. a list of rate matrices: [Q1, Q2, Q3].
 */
public class DoubleArray3D extends ArrayFunction<Double[][][]> {

    Value<Double[][]>[] x;

    public DoubleArray3D(Value<Double[][]>... x) {
        this.x = x;
        super.setInput(x);
    }

    @GeneratorInfo(name = "doubleArray", description = "The constructor function for an array of 2d arrays of doubles.")
    public Value<Double[][][]> apply() {

        Double[][][] values = new Double[x.length][][];

        for (int i = 0; i < x.length; i++) {
            if (x[i] != null) // handle null
                values[i] = x[i].value();
        }

        return new Value<>(null, values, this);
    }

    @Override
    public Value<Double[][]>[] getValues() {
        return x;
    }

    @Override
    public void setElement(Value value, int i) {
        x[i] = value;
    }

}
