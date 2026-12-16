import org.antlr.v4.runtime.*; import java.nio.file.*;
public class Tree { public static void main(String[] a) throws Exception {
  for (String f : a) {
    String s = Compare.prep(Files.readString(Paths.get(f)));
    newg.LPhyLexer lx = new newg.LPhyLexer(CharStreams.fromString(s)); lx.removeErrorListeners();
    newg.LPhyParser p = new newg.LPhyParser(new CommonTokenStream(lx)); p.removeErrorListeners();
    Compare.Errs e = new Compare.Errs(); p.addErrorListener(e);
    newg.LPhyParser.InputContext t = p.input();
    String top = "";
    for (int i = 0; i < t.getChildCount(); i++) {
      var c = t.getChild(i);
      String name = c instanceof ParserRuleContext r ? p.getRuleNames()[r.getRuleIndex()] : "'" + c.getText().replace("\n","\\n") + "'";
      if (c instanceof newg.LPhyParser.Structured_inputContext si) name += "(data=" + (si.datablock()!=null) + ",model=" + (si.modelblock()!=null) + ")";
      top += name + " ";
    }
    System.out.printf("%-32s input -> %s  errs=%s%n", Paths.get(f).getFileName(), top.trim(), e.msgs);
  }
}}
