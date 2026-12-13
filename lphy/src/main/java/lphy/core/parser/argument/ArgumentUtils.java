package lphy.core.parser.argument;

import lphy.core.model.GeneratorUtils;
import lphy.core.model.Value;
import lphy.core.model.annotation.ParameterInfo;
import lphy.core.model.datatype.DoubleArray2DValue;
import lphy.core.model.datatype.DoubleArrayValue;
import lphy.core.model.datatype.DoubleValue;

import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ArgumentUtils {

    /**
     * @param constructor
     * @return an array of the generic types of arguments of the given constructor.
     */
    public static Class[] getParameterTypes(Constructor constructor) {
        Type[] generics = constructor.getGenericParameterTypes();
        Class[] types = new Class[generics.length];
        for (int i = 0; i < generics.length; i++) {
            types[i] = GeneratorUtils.getClass(generics[i]);
        }
        return types;
    }

    public static List<Argument> getArguments(Class<?> c, int constructorIndex) {
        return getArguments(c.getConstructors()[constructorIndex]);
    }

    public static List<Argument> getArguments(Constructor constructor) {

        List<Argument> arguments = new ArrayList<>();

        Annotation[][] annotations = constructor.getParameterAnnotations();
        Class<?>[] parameterTypes = getParameterTypes(constructor);

        // top for loop
        for (int i = 0; i < annotations.length; i++) {
            Annotation[] annotations1 = annotations[i];
            for (Annotation annotation : annotations1) {
                if (annotation instanceof ParameterInfo) {
                    arguments.add(new Argument(i, (ParameterInfo) annotation, parameterTypes[i]));
                }
            }
        }
        return arguments;
    }

    /**
     * @param arguments the arguments of the Generator
     * @param initArgs the parallel array of initial arguments that match the arguments of the generator - may contain nulls where no name match
     * @param params the map of all params, may be more than non-null in initial arguments
     * @param lightweight
     * @return       if the types of values parsed from lphy script are matching
     *               the required types from the implemented function or distribution.
     */
    public static boolean matchingParameterTypes(List<Argument> arguments, Object[] initArgs, Map<String, Value> params, boolean lightweight) {

        int count = 0;
        for (int i = 0; i < arguments.size(); i++) {
            Argument argumentInfo = arguments.get(i);
            Object arg = initArgs[i];

            if (arg != null) {
                Class parameterType = argumentInfo.type;
                Object value = lightweight ? arg : ((Value) arg).value();
                if (value == null) { // null fits any reference type, so there is no type to check
                    count += 1;
                    continue;
                }
                Class valueType = value.getClass();

                // this code only checks whether types are matching, the cast has to be inside the function or distribution.
                // check if the type is an array, e.g. TimeTreeNode[].
                if (parameterType.isArray()) {
                    if (!valueType.isArray())
                        return false; // invalid, if given type is array, but required parameter type is not array

                    Object[] arr = (Object[]) value;
                    Class paramCompType = parameterType.getComponentType();
                    for (Object o : arr) {
                        // this make "Value<Object[]> clades" works, when the given value type is TimeTreeNode[].
                        // a null element fits any component type
                        if (o != null && ! paramCompType.isAssignableFrom(o.getClass()) ) {
                            return false; // check if each component type matches
                        }
                    }
                } else if (!parameterType.isAssignableFrom(valueType)) {
                    return false;
                }

                // if the value type is matched to one argument, then plus 1
                count += 1;

            } else {
                if (!argumentInfo.optional)
                    return false;
            }
        }
        return params == null || count == params.size();
    }

    /**
     * Integer literals where a Double is expected (#594): an argument declared as Double, Double[] or Double[][]
     * is given an integer literal, e.g. diffRate=1 or rates=[1, 2]. Such a literal is replaced by the equal
     * Double literal, as if the script had said 1.0, so it matches the argument and the generator gets a Double.
     * A literal also gains one level of array, e.g. Integer[] for a Double argument, for vector matching.
     * <p>
     * Only literals (anonymous constants) are replaced: nothing else refers to them and they never change.
     * A named or random integer is a node of the model that others may use and that is re-sampled, so it is
     * left as it is.
     *
     * @return the arguments with every such literal replaced; initArgs itself if there is none
     */
    public static Object[] promoteIntegerLiterals(List<Argument> arguments, Object[] initArgs) {
        Object[] promoted = initArgs;
        for (int i = 0; i < arguments.size() && i < initArgs.length; i++) {
            if (!(initArgs[i] instanceof Value<?> value) || !value.isConstant() || !value.isAnonymous()) continue;
            if (baseComponentType(arguments.get(i).type) != Double.class) continue;
            Value<?> asDouble = asDoubleLiteral(value.value());
            if (asDouble == null) continue;
            if (promoted == initArgs) promoted = initArgs.clone();
            promoted[i] = asDouble;
        }
        return promoted;
    }

    /**
     * @return true if promoted is the Double literal that {@link #promoteIntegerLiterals} makes from the
     * integer literal given
     */
    public static boolean isPromotionOf(Value<?> given, Value<?> promoted) {
        if (!given.isConstant() || !given.isAnonymous() || !promoted.isConstant() || !promoted.isAnonymous()) return false;
        if (given.value() == null || promoted.value() == null) return false;
        Value<?> expected = asDoubleLiteral(given.value());
        return expected != null && java.util.Objects.deepEquals(expected.value(), promoted.value());
    }

    /** @return the type itself, or the component type of an array type, of any depth */
    private static Class<?> baseComponentType(Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        return type;
    }

    /** @return the Double literal equal to an Integer, Integer[] or Integer[][] value, or null for anything else */
    private static Value<?> asDoubleLiteral(Object value) {
        if (value instanceof Integer x) return new DoubleValue(null, x.doubleValue());
        if (value instanceof Integer[] x) return new DoubleArrayValue(null, toDoubles(x));
        if (value instanceof Integer[][] x) {
            Double[][] d = new Double[x.length][];
            for (int i = 0; i < x.length; i++) d[i] = x[i] == null ? null : toDoubles(x[i]);
            return new DoubleArray2DValue(null, d);
        }
        return null;
    }

    private static Double[] toDoubles(Integer[] x) {
        Double[] d = new Double[x.length];
        for (int i = 0; i < x.length; i++) d[i] = x[i] == null ? null : x[i].doubleValue();
        return d;
    }

    /**
     * @return a hint for an argument declared as Double that is given a named or random integer, which
     * {@link #promoteIntegerLiterals} leaves as it is; an empty string if there is none
     */
    public static String integerForDoubleHint(List<Argument> arguments, Object[] initArgs) {
        for (int i = 0; i < arguments.size() && i < initArgs.length; i++) {
            if (!(initArgs[i] instanceof Value<?> value) || value.value() == null) continue;
            Class<?> valueBase = baseComponentType(value.value().getClass());
            if (valueBase == Integer.class && baseComponentType(arguments.get(i).type) == Double.class)
                return " The argument '" + arguments.get(i).name + "' needs a decimal number, but '" +
                        (value.isAnonymous() ? value.codeString() : value.getId()) + "' is an integer:" +
                        " write it with a decimal point, e.g. 2.0 instead of 2.";
        }
        return "";
    }

    public static List<ParameterInfo> getAllParameterInfo(Class c) {
        ArrayList<ParameterInfo> pInfo = new ArrayList<>();
        for (Constructor constructor : c.getConstructors()) {
            pInfo.addAll(GeneratorUtils.getParameterInfo(constructor));
        }
        return pInfo;
    }
}
