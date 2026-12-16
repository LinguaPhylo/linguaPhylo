import org.antlr.v4.runtime.*;
import java.util.*;

// Old vs new grammar on special cases that earlier LPhy allowed (or rejected).
public class Special {
    // strip the new top-level parts, so the trees below structured_input can be compared
    static String body(String tree) {
        return tree.replace(" ;)", ")").replace(" <EOF>)", ")");
    }
    public static void main(String[] a) {
        LinkedHashMap<String,String> c = new LinkedHashMap<>();
        c.put("console single statement, no ;", "x = 1.0");
        c.put("console line wrapped as data block", "data {\nL = 200;}");
        c.put("console line wrapped as model block", "model {\nx ~ Normal(mean=0.0, sd=1.0);}");
        c.put("console wrapped, statement without ;", "model {\nx ~ Normal(mean=0.0, sd=1.0)}");
        c.put("several statements on one line (inline)", "n = 10; θ ~ LogNormal(meanlog=3.0, sdlog=0.5); ψ ~ Coalescent(theta=θ, n=n)");
        c.put("whole script on one line with blocks", "data { L = 200; } model { x ~ Normal(mean=0.0, sd=1.0); }");
        c.put("no blocks, = then ~", "n = 16;\nθ ~ LogNormal(meanlog=3.0, sdlog=0.5);\nψ ~ Coalescent(theta=θ, n=n);\n");
        c.put("no blocks, ~ first then =", "θ ~ LogNormal(meanlog=3.0, sdlog=0.5);\nn = 16;\n");
        c.put("no blocks, only =", "a = 1;\nb = a + 2;\n");
        c.put("data block only", "data {\n  L = 200;\n}\n");
        c.put("model block only", "model {\n  x ~ Normal(mean=0.0, sd=1.0);\n}\n");
        c.put("empty blocks", "data {\n}\nmodel {\n}\n");
        c.put("data block, then statements without model keyword", "data {\n  L = 200;\n}\nx ~ Normal(mean=0.0, sd=1.0);\n");
        c.put("statements, then model block", "L = 200;\nmodel {\n  x ~ Normal(mean=0.0, sd=1.0);\n}\n");
        c.put("ends with }; (no newline)", "model {\n  x ~ Normal(mean=0.0, sd=1.0);\n};");
        c.put("ends with }; and a newline", "model {\n  x ~ Normal(mean=0.0, sd=1.0);\n};\n");
        c.put("ends with ;; (double semicolon)", "x = 1.0;;");
        c.put("trailing comment, no final ;", "x = 1.0; // done");
        c.put("trailing block comment", "x = 1.0; /* done */");
        c.put("statement then comment without ;", "x = 1.0 // missing semicolon");
        c.put("empty", "");
        c.put("whitespace only", "  \n\t\n");
        c.put("comments only", "// a\n/* b */\n");
        c.put("Windows line endings", "data {\r\n  L = 200;\r\n}\r\nmodel {\r\n  x ~ Normal(mean=0.0, sd=1.0);\r\n}\r\n");
        c.put("names starting with keywords", "functionRate = 1.0; modelRate = 3.0; dataSize = 4; function_1 = 5;");
        c.put("keywords inside strings", "s = \"function model data { }\";");
        c.put("Greek and unicode names", "θ = 1.0; Θ = 2.0; ρ_1 = θ * Θ;");
        c.put("method call, indexing, ranges", "ψ ~ Coalescent(theta=1.0, n=4); h = ψ.rootAge(); v = [1,2,3]; w = v[0:1]; r = 0:3;");
        c.put("ranged variable on the left", "x[0] = 1.0;");
        c.put("map function", "m = {a=1, b=2};");
        c.put("unnamed function arguments", "y = log(2.0); z = max(1.0, 2.0);");
        c.put("replicates and vector arguments", "x ~ Normal(mean=[0.0, 1.0], sd=1.0, replicates=3);");
        c.put("macro text not expanded (raw)", "n = {{n = 10}};");
        c.put("REPL console command (? prefix)", "?help");
        c.put("statement after model block", "model {\n  a ~ Normal(mean=0.0, sd=1.0);\n}\nb = a + 1.0;\n");
        c.put("data block after model block", "model {\n  a ~ Normal(mean=0.0, sd=1.0);\n}\ndata {\n  n = 1;\n}\n");
        c.put("two model blocks", "model {\n  a ~ Normal(mean=0.0, sd=1.0);\n}\nmodel {\n  b ~ Normal(mean=0.0, sd=1.0);\n}\n");
        c.put("stray closing brace", "x = 1.0;\n}\ny = 2.0;\n");
        c.put("unbalanced: missing closing brace", "model {\n  a ~ Normal(mean=0.0, sd=1.0);\n");
        c.put("'function' used as a name (now reserved)", "function = 1.0;");

        System.out.printf("%-48s | %-26s | %-34s | %s%n", "case", "old grammar", "new grammar", "same body?");
        for (var e : c.entrySet()) {
            String s = Compare.prep(e.getValue());
            var o = Compare.oldParse(s);
            var n = Compare.newParse(s);
            String os = !o.errs().isEmpty() ? "ERROR " + o.errs().get(0) : (o.consumedAll() ? "ok" : "ok, REST IGNORED");
            String ns = !n.errs().isEmpty() ? "ERROR " + n.errs().get(0) : (n.consumedAll() ? "ok" : "ok, REST IGNORED");
            boolean same = o.errs().isEmpty() && n.errs().isEmpty() && o.body().equals(n.body());
            System.out.printf("%-48s | %-26.26s | %-34.34s | %s%n", e.getKey(), os, ns,
                    (o.errs().isEmpty() && n.errs().isEmpty()) ? (same ? "yes" : "NO") : "-");
        }
    }
}
