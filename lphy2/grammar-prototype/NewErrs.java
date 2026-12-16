import java.nio.file.*; import java.util.stream.*;
public class NewErrs { public static void main(String[] a) throws Exception {
  int n=0, bad=0;
  for (String d : a) try (Stream<Path> st = Files.walk(Paths.get(d))) {
    for (Path f : st.filter(x -> x.toString().endsWith(".lphy")).sorted().toList()) {
      n++; String s = Compare.prep(Files.readString(f));
      var o = Compare.oldParse(s); var r = Compare.newParse(s);
      if (!r.errs().isEmpty() || !o.errs().isEmpty()) { bad++; System.out.println(f.getFileName() + "\n   old=" + o.errs() + "\n   new=" + r.errs()); }
    } }
  System.out.println("files=" + n + " with errors=" + bad);
}}
