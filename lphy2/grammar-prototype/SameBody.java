import java.nio.file.*; import java.util.stream.*;
public class SameBody { public static void main(String[] a) throws Exception {
  int n=0, same=0;
  for (String d : a) try (Stream<Path> st = Files.walk(Paths.get(d))) {
    for (Path f : st.filter(x -> x.toString().endsWith(".lphy")).sorted().toList()) {
      n++; String s = Compare.prep(Files.readString(f));
      var o = Compare.oldParse(s); var r = Compare.newParse(s);
      if (o.body().equals(r.body()) && o.errs().isEmpty() == r.errs().isEmpty()) same++; else System.out.println("DIFF " + f);
    } }
  System.out.println("files=" + n + " same structured_input tree=" + same);
}}
