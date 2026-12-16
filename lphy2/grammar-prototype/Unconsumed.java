import java.nio.file.*; import java.util.stream.*;
public class Unconsumed { public static void main(String[] a) throws Exception {
  int n=0, bad=0;
  for (String d : a) try (Stream<Path> st = Files.walk(Paths.get(d))) {
    for (Path f : st.filter(x -> x.toString().endsWith(".lphy")).sorted().toList()) {
      n++; var r = Compare.oldParse(Compare.prep(Files.readString(f)));
      if (!r.consumedAll() || !r.errs().isEmpty()) { bad++; System.out.println(f + " consumed=" + r.consumedAll() + " errs=" + r.errs()); }
    } }
  System.out.println("old grammar: files=" + n + " not fully parsed=" + bad);
}}
