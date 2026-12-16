import java.nio.file.*; import java.util.*; import java.util.regex.*; import java.util.stream.*;
// Checks the EXPECT-ERROR header of each invalid example against the prototype grammar:
// kind=syntax must give a syntax error on the stated line; other kinds must parse cleanly.
public class CheckInvalid { public static void main(String[] a) throws Exception {
  Pattern h = Pattern.compile("^// EXPECT-ERROR kind=(\\w+) line=(\\d+): .+");
  int ok = 0, bad = 0;
  try (Stream<Path> st = Files.list(Paths.get(a[0]))) {
    for (Path f : st.filter(x -> x.toString().endsWith(".lphy")).sorted().toList()) {
      String src = Files.readString(f);
      Matcher m = h.matcher(src.lines().findFirst().orElse(""));
      if (!m.matches()) { System.out.println("NO HEADER  " + f.getFileName()); bad++; continue; }
      String kind = m.group(1); int line = Integer.parseInt(m.group(2));
      var r = Compare.newParse(Compare.prep(src));
      String verdict;
      if (kind.equals("syntax")) {
        int first = r.errs().isEmpty() ? -1 : Integer.parseInt(r.errs().get(0).split(":")[0]);
        verdict = first == line ? "ok" : "MISMATCH (first syntax error at line " + first + ") " + r.errs();
      } else verdict = r.errs().isEmpty() && r.consumedAll() ? "ok" : "UNEXPECTED SYNTAX ERROR " + r.errs();
      if (verdict.equals("ok")) ok++; else bad++;
      System.out.printf("%-10s %-34s %s%n", kind, f.getFileName(), verdict);
    } }
  System.out.println("ok=" + ok + " problems=" + bad);
}}
