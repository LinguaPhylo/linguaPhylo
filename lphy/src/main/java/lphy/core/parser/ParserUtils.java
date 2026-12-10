package lphy.core.parser;

import lphy.core.logger.LoggerUtils;
import lphy.core.model.DeterministicFunction;
import lphy.core.model.Generator;
import lphy.core.model.Value;
import lphy.core.parser.argument.Argument;
import lphy.core.parser.argument.ArgumentUtils;
import lphy.core.spi.LoaderManager;
import lphy.core.vectorization.IID;
import lphy.core.vectorization.VectorMatchUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static lphy.core.vectorization.IID.REPLICATES_PARAM_NAME;

/**
 * Methods for {@link LPhyListenerImpl}
 */
public class ParserUtils {

    private static final int MAX_UNNAMED_ARGS = 3;

    /** deprecation messages already emitted, so each is logged only once */
    private static final Set<String> warnedDeprecations = ConcurrentHashMap.newKeySet();

    /** Log a deprecation warning the first time a given message is encountered. */
    private static void warnDeprecated(String message) {
        if (warnedDeprecations.add(message))
            LoggerUtils.log.warning(message);
    }

    public static List<Generator> getMatchingFunctions(String name, Value[] argValues) {
        List<Generator> matches = new ArrayList<>();
        for (Class functionClass : LoaderManager.getFunctionClasses(name)) {
            matches.addAll(getFunctionByArguments(name, argValues, functionClass));
        }
        return matches;
    }

    public static List<Generator> getMatchingFunctions(String name, Map<String, Value> arguments) {
        List<Generator> matches = new ArrayList<>();
        Set<Class<?>> functions = LoaderManager.getFunctionClasses(name);
        if (functions != null) {
            warnIfDeprecatedName(name);
            for (Class functionClass : functions) {
                matches.addAll(getGeneratorByArguments(name, arguments, functionClass));
            }
        }
        return matches;
    }

    public static List<Generator> getMatchingGenerativeDistributions(String name, Map<String, Value> arguments) {
        List<Generator> matches = new ArrayList<>();

        Set<Class<?>> generators = LoaderManager.getAllGenerativeDistributionClasses(name);

        if (generators != null) {
            warnIfDeprecatedName(name);
            for (Class genClass : generators) {
                matches.addAll(getGeneratorByArguments(name, arguments, genClass));
            }
        } else {
            LoggerUtils.log.severe("No generator with name " + name + " available.");
        }
        return preferDirectMatches(matches);
    }

    /**
     * When a call matches a generator directly and also matches another generator wrapped in
     * {@link IID}, drop the IID matches. A generator that declares the replicates argument handles
     * replicates itself, e.g. Bernoulli(p, replicates) is BernoulliMulti, not IID(Bernoulli).
     * Without this, which match comes first, and so which one the parser picks, is arbitrary.
     * @param matches  the matching generators, possibly including IIDs
     * @return the matches without IIDs, unless every match is an IID
     */
    static List<Generator> preferDirectMatches(List<Generator> matches) {
        if (matches.size() < 2) return matches;
        // a null is a generator that failed to construct: it is not a direct match
        List<Generator> direct = matches.stream().filter(g -> g != null && !(g instanceof IID)).toList();
        return direct.isEmpty() ? matches : new ArrayList<>(direct);
    }

    /** Warn if {@code name} is a deprecated generator/function alias, pointing to the canonical name. */
    private static void warnIfDeprecatedName(String name) {
        String canonical = LoaderManager.getCanonicalGeneratorName(name);
        if (canonical != null)
            warnDeprecated("'" + name + "' is a deprecated name; use '" + canonical + "' instead.");
    }

    //*** private ***//

    private static List<Generator> getGeneratorByArguments(String name, Map<String, Value> arguments, Class generatorClass) {

        List<Generator> matches = new ArrayList<>();

        // Constructors that match the argument names. When several constructors share the same
        // argument names but differ in types (e.g. PhyloCTMC with Q as a rate matrix or as an
        // epoch rate model), only those whose types also match are constructed.
        Constructor[] constructors = generatorClass.getConstructors();
        int nameMatches = 0;
        for (Constructor constructor : constructors)
            if (match(arguments, ArgumentUtils.getArguments(constructor))) nameMatches++;

        for (Constructor constructor : constructors) {
            List<Argument> argumentInfo = ArgumentUtils.getArguments(constructor);
            List<Object> initargs = new ArrayList<>();

            if (match(arguments, argumentInfo)) {

                for (int i = 0; i < argumentInfo.size(); i++) {
                    Argument argument = argumentInfo.get(i);
                    String key = argument.matchingKey(arguments.keySet());
                    Value arg = key != null ? arguments.get(key) : null;
                    if (arg != null) {
                        // a deprecated alias was used: canonicalise the key in the shared arguments
                        // map so the downstream setInput() call uses the generator's real param name
                        if (!key.equals(argument.name)) {
                            warnDeprecated("Argument '" + key + "' of '" + name +
                                    "' is a deprecated name; use '" + argument.name + "' instead.");
                            arguments.remove(key);
                            arguments.put(argument.name, arg);
                        }
                        initargs.add(arg);
                    } else if (!argument.optional) {
                        throw new RuntimeException("Required argument " + argument.name + " not found!");
                    } else {
                        initargs.add(null);
                    }
                }

                Object[] args = initargs.toArray();
                // a type mismatch is only an error if no other constructor can take these arguments
                if (nameMatches > 1 && !typesMatch(argumentInfo, args))
                    continue;
                matches.add(constructGenerator(name, constructor, argumentInfo, args, arguments,false));
            }
        }
        return matches;
    }

    /**
     * Whether every given argument value fits its parameter of this constructor, either directly
     * or as the element type of an array (vectorization). IID replicates fit directly.
     */
    static boolean typesMatch(List<Argument> argumentInfo, Object[] initargs) {
        for (int i = 0; i < argumentInfo.size(); i++) {
            if (initargs[i] == null) continue; // optional or missing: already checked by match()
            Object value = ((Value<?>) initargs[i]).value();
            if (value == null) continue; // null fits any reference type, as in ArgumentUtils.matchingParameterTypes
            Class<?> type = argumentInfo.get(i).type;
            Class<?> valueClass = value.getClass();
            boolean fits = type.isAssignableFrom(valueClass) ||
                    (valueClass.isArray() && type.isAssignableFrom(valueClass.getComponentType()));
            if (!fits) return false;
        }
        return true;
    }

    /**
     * A match occurs if the required parameters are in the argument map and the remaining arguments in the map match names of optional arguments.
     *
     * an iid match occurs if the required parameters are in the argument map and the remaining arguments include "replicates" and are otherwise named matchs for the optional arguments
     *
     * @param arguments the arguments that are attempting to be passed.
     * @param argumentInfo the arguments of the constructor
     * @return
     */
    private static boolean match(Map<String, Value> arguments, List<Argument> argumentInfo) {

        // each argument consumes its supplying key (canonical name or a deprecated alias);
        // a required argument with no supplying key fails the match
        Set<String> keys = new TreeSet<>(arguments.keySet());

        for (Argument argumentInf : argumentInfo) {
            String key = argumentInf.matchingKey(keys);
            if (key != null) {
                keys.remove(key);
            } else if (!argumentInf.optional) {
                return false;
            }
        }

        // any remaining keys (other than "replicates") mean the arguments do not match
        return keys.size() == 0 || (keys.size() == 1 && keys.contains(REPLICATES_PARAM_NAME));
    }

    private static List<DeterministicFunction> getFunctionByArguments(String name, Value[] argValues, Class generatorClass) {

        List<DeterministicFunction> matches = new ArrayList<>();
        for (Constructor constructor : generatorClass.getConstructors()) {
            List<Argument> arguments = ArgumentUtils.getArguments(constructor);

            // unnamed args
            if (argValues.length == arguments.size() &&
                    (argValues.length > 0 && argValues.length <= MAX_UNNAMED_ARGS) ){
                DeterministicFunction f = (DeterministicFunction) constructGenerator(name, constructor, arguments, argValues, null, false);
                if (f != null) {
                    matches.add(f);
                }
            } else if (argValues.length == 0 && arguments.stream().allMatch(x -> x.optional)) {
                DeterministicFunction f = (DeterministicFunction) constructGenerator(name, constructor, arguments, new Object[arguments.size()], null, false);
                if (f != null) {
                    matches.add(f);
                }
            }
        }
        return matches;
    }

    /**
     * @param name the name of the generator
     * @param constructor the constructor
     * @param arguments
     * @param initargs
     * @param params
     * @param lightweight
     * @return
     */
    private static Generator constructGenerator(String name, Constructor constructor, List<Argument> arguments, Object[] initargs, Map<String, Value> params, boolean lightweight) {
        try {
            if (ArgumentUtils.matchingParameterTypes(arguments, initargs, params, lightweight)) {
                return (Generator) constructor.newInstance(initargs);
            } else if (IID.match(constructor, arguments, initargs, params)) {
                IID iid = new IID(constructor, initargs, params);
                // if replicates = 1, do not apply IID
//                if (iid.size() == 1) {
//                    return (Generator) constructor.newInstance(initargs);
//                } else
                    return iid;
            } else if (VectorMatchUtils.vectorMatch(arguments, initargs) > 0) {
                // do vector match
                return VectorMatchUtils.vectorGenerator(constructor, arguments, initargs);
            } else {
                throw new RuntimeException("ERROR! No match in '" + name + "' constructor arguments, including vector match! ");
            }

        } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
            LoggerUtils.logStackTrace(e);
            LoggerUtils.log.severe("Parsing generator " + name + " failed.");
        }
        return null;
    }
}
