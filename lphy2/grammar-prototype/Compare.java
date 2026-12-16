import org.antlr.v4.runtime.*;
import org.antlr.v4.runtime.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

// Parses each .lphy with the old and the new grammar and compares the results.
public class Compare {
    static class Errs extends BaseErrorListener {
        List<String> msgs = new ArrayList<>();
        public void syntaxError(Recognizer<?,?> r, Object o, int line, int col, String msg, RecognitionException e) {
            msgs.add(line + ":" + col + " " + msg);
        }
    }
    record Result(String tree, List<String> errs, boolean consumedAll, int definitions, String body) {}

    static String prep(String s) {            // as LPhyParserAction.parse does
        if (!s.endsWith(";") && !s.trim().isEmpty()) s = s + ";";
        return s;
    }
    static boolean consumed(CommonTokenStream ts, ParserRuleContext ctx) {
        ts.fill();
        int stop = ctx.getStop() == null ? -1 : ctx.getStop().getTokenIndex();
        int semis = 0;
        for (Token t : ts.getTokens()) {
            if (t.getTokenIndex() <= stop || t.getChannel() != Token.DEFAULT_CHANNEL || t.getType() == Token.EOF) continue;
            if (t.getText().equals(";") && semis == 0) { semis++; continue; }   // the ';' appended by prep()
            return false;
        }
        return true;
    }
    static Result oldParse(String s) {
        Errs e = new Errs();
        oldg.LPhyLexer lx = new oldg.LPhyLexer(CharStreams.fromString(s)); lx.removeErrorListeners(); lx.addErrorListener(e);
        CommonTokenStream ts = new CommonTokenStream(lx);
        oldg.LPhyParser p = new oldg.LPhyParser(ts); p.removeErrorListeners(); p.addErrorListener(e);
        ParserRuleContext t = p.input();
        return new Result(t.toStringTree(p), e.msgs, consumed(ts, t), 0, t.getChildCount() > 0 && t.getChild(0) instanceof ParserRuleContext r ? r.toStringTree(p) : "");
    }
    static Result newParse(String s) {
        Errs e = new Errs();
        newg.LPhyLexer lx = new newg.LPhyLexer(CharStreams.fromString(s)); lx.removeErrorListeners(); lx.addErrorListener(e);
        CommonTokenStream ts = new CommonTokenStream(lx);
        newg.LPhyParser p = new newg.LPhyParser(ts); p.removeErrorListeners(); p.addErrorListener(e);
        newg.LPhyParser.InputContext t = p.input();
        int defs = t.definition_list() == null ? 0 : t.definition_list().definition().size();
        ParserRuleContext b = t.structured_input() != null ? t.structured_input() : t.free_lines();
        return new Result(t.toStringTree(p), e.msgs, consumed(ts, t), defs, b == null ? "" : b.toStringTree(p));
    }

    public static void main(String[] a) throws Exception {
        String mode = a[0];
        List<Path> files = new ArrayList<>();
        for (int i = 1; i < a.length; i++)
            try (Stream<Path> st = Files.walk(Paths.get(a[i]))) {
                st.filter(f -> f.toString().endsWith(".lphy")).sorted().forEach(files::add);
            }
        int same = 0, diff = 0;
        for (Path f : files) {
            String s = prep(Files.readString(f));
            Result n = newParse(s);
            if (mode.equals("compat")) {
                Result o = oldParse(s);
                boolean eq = o.tree.equals(n.tree) && o.errs.equals(n.errs) && o.consumedAll == n.consumedAll && n.definitions == 0;
                if (eq) same++; else { diff++; System.out.println("DIFF " + f + "\n  old errs=" + o.errs + " consumed=" + o.consumedAll + "\n  new errs=" + n.errs + " consumed=" + n.consumedAll + " defs=" + n.definitions); }
            } else {
                System.out.printf("%-60s defs=%d consumedAll=%s errs=%s%n", f.getFileName(), n.definitions, n.consumedAll, n.errs);
            }
        }
        if (mode.equals("compat")) System.out.println("files=" + files.size() + " identical=" + same + " different=" + diff);
    }
}
