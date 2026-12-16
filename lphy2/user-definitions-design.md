# User-defined `model` and `function` in LPhy: design notes (issue #593)

Status: **design and grammar prototype only; nothing in `lphy/` changed yet** (2026-12-16).
Issue: https://github.com/LinguaPhylo/linguaPhylo/issues/593 (part 2 of lphy2, #577).
Related bug issue: https://github.com/LinguaPhylo/linguaPhylo/issues/608 (expression bugs).

Files in `lphy2/`:
- `user-definitions-design.md`: this file; everything needed to continue.
- `grammar-prototype/LPhy.g4.diff`: the proposed grammar, as a diff against the current
  `lphy/src/main/java/lphy/core/parser/antlr/LPhy.g4`. Only the diff is kept, not a full copy:
  the current grammar carries a BSD licence header with copyright names, which must stay in any
  full copy, and this folder has no person names. To get the proposed grammar:
  `patch -o <out>/LPhy.g4 lphy/src/main/java/lphy/core/parser/antlr/LPhy.g4 lphy2/grammar-prototype/LPhy.g4.diff`,
  or, to change the real grammar in place, `patch -p0 < lphy2/grammar-prototype/LPhy.g4.diff`
  from the repo root. (Checked: the diff recreates the proposed grammar byte for byte.)
- `grammar-prototype/*.java`: the throw-away harness used to check the grammar (sections 3.3, 3.4,
  3.6, 7.1). `Compare.java` holds the shared parse code; `Tree.java` prints the top-level structure
  of each parse; `Special.java` holds the 40 special cases; `SameBody.java` compares all repo
  scripts; `NewErrs.java` / `Unconsumed.java` list syntax errors and unparsed tails;
  `CheckInvalid.java` checks the headers of the invalid examples.
- `docs-draft/language_specification-script-structure.md`: user documentation to apply to
  `language_specification.md` with the implementation (section 3.5).
- `definition-examples/`: example scripts in the new syntax; `invalid/` has one script per error
  (section 7.1). They are kept out of `examples/`, which `LPhyExamplesTest` runs.

Rules for this folder: no person names in any file (cite issue numbers instead); no result keyword
anywhere (Q9).

## 1. Requirements and decisions

Requirements:
1. A user-defined generative distribution uses the keyword **`model`**, followed by a name that
   follows the LPhy convention for distributions: **first letter a capital**, e.g.
   `model TruncatedDist(...) {}`. The issue calls it `distribution`. The parser validates its `~`
   statements.
2. A user-defined deterministic function uses the keyword **`function`**, followed by a name that
   follows the LPhy convention for functions: **first letter a small letter**, e.g.
   `function myFunc(...) {}`. It must not contain `~`, the same rule as the `data {}` block.
   (Requirements 1 and 2 were corrected on 2026-12-16 to add the naming rule.)
   The naming rule applies **only to user definitions** (`model Name(...) {}`,
   `function name(...) {}`). **The existing `model {}` block has no name and must stay exactly as it
   is**, in grammar, parsing and behaviour, as must the `data {}` block.
3. The new grammar is added so that **every current script still parses and gives the same result**.
4. New classes, and changes to current classes, for 1–3.
5. Tests that keep 1–4 working.
6. Example scripts, including Truncated and Offset distributions written with existing LPhy.
   The concepts come from beast3 `beast.base.spec.inference.distribution.TruncatedReal` and `OffsetReal`.

Decisions (2026-12-16):

| # | Question | Decision |
|---|---|---|
| Q1 | What makes a `model` valid? | Its body must have **at least one `~`**; otherwise it is an error that says to use `function`. Consequence of Q9: a one-statement alias such as `model LN(m, s) { x ~ LogNormal(meanlog=m, sdlog=s); }` has a `~`, so it is valid. |
| Q2 | Can a `model` give a calculated value (needed for Truncated/Offset)? | Yes: when its last statement uses `=` (case b, section 4.2). A definition's rules never depend on the call's inputs (section 4.3). |
| Q3 | Where do definitions go? | Only `model Name(...) {}` / `function name(...) {}` definitions, at the top of a script, before `data {}` / `model {}` / statements. **No `define {}` block.** |
| Q4 | Ids of internal variables | Function variables have no id. Model variables: **`<callerVar>_<localVar>`**, e.g. `D1_kappa`, chosen over `D1.kappa` (section 5). The result variable takes the caller's id itself. |
| Q5 | Multi-output `model` (issue open question 11) | Not dropped: TODO, to extend later with IID / vectorisation (section 11). |
| Q6 | The expression bugs found while checking | Logged in #608 with steps to replicate. Fix later, separately from #593. |
| Q7 | `';'* EOF` on `input` | **Yes**, **with clear documentation** (section 3.5). Needed so that a misplaced definition, also in a script without blocks (section 3.4), is an error and not silently dropped. |
| Q8 | Names of definitions (correction to requirements 1 and 2) | A `model` name starts with a capital letter, a `function` name with a small letter; anything else is an error from the validator (section 4.4). |
| Q9 | How does a definition give its result? | **The last statement of the body is the result. There is no result keyword.** `~` or `=` in that statement decides whether the caller's variable is random or calculated (section 4.2). This replaced an earlier draft with an explicit result keyword, and settled that draft's open question about giving back a bare variable. |

## 2. Syntax

```
function myK80(kappa) {
  Q = gtr(rates=[1.0, kappa, 1.0, 1.0, kappa, 1.0], freq=[0.25, 0.25, 0.25, 0.25]);
}

model HKYGammaAlignment(tree, L, ncat=4) {
  kappa ~ LogNormal(meanlog=1.0, sdlog=0.5);
  freq ~ Dirichlet(conc=[2.0, 2.0, 2.0, 2.0]);
  shape ~ LogNormal(meanlog=0.0, sdlog=2.0);
  siteRates ~ DiscretizeGamma(shape=shape, ncat=ncat, replicates=L);
  alignment ~ PhyloCTMC(tree=tree, L=L, Q=hky(kappa=kappa, freq=freq), siteRates=siteRates);
}

data { ... }          // optional, unchanged
model { ... }         // optional, unchanged
```

- Definitions come **first**. Later, `import` statements will go before them.
- `model Name(` and `model {` differ at the second token (`NAME` vs `{`), so the existing `model`
  keyword is reused with no ambiguity.
- **Definition vs block**: `model TruncatedDist(...) { ... }` is a *definition* (a name, parameters,
  a body whose last statement is the result). `model { ... }` is the existing *model block* (no
  name, no parameters). They only share the keyword. The model block is not changed in any way,
  and none of the definition rules apply to it: the naming rule, the `~` rule (Q1), the result
  rules, closed scope and expansion.
- **Names follow the LPhy convention** (section 4.4): `model` names start with a capital letter
  (`TruncatedDist`, `HKYGammaAlignment`), `function` names with a small letter (`myFunc`, `myK80`).
- Parameters are written `name` or `name=defaultExpression`. Required ones come before optional ones.
  A default may use constants and the parameters before it (`model M(L, n=L*2)`), nothing else.
- Body: one or more ordinary statements (`=` or `~`). **The last statement is the result.**
- A closing `}` may be followed by an optional `;`.

## 3. Grammar

### 3.1 The change (full diff in `grammar-prototype/LPhy.g4.diff`)

```diff
-input: structured_input | free_lines;
+input: definition_list? (structured_input | free_lines) ';'* EOF;
 ...
 MODEL:              'model';
+FUNCTION:           'function';
 ...
+definition_list: definition+;
+definition: model_definition | function_definition;
+model_definition: MODEL NAME '(' param_list? ')' '{' definition_body '}' ';'?;
+function_definition: FUNCTION NAME '(' param_list? ')' '{' definition_body '}' ';'?;
+param_list: param (',' param)*;
+param: NAME (ASSIGN expression)?;
+definition_body: relation_list;
```

### 3.2 Why it is designed this way
- **A body is `relation_list`**, the rule already used inside the `model {}` block: one or more `=` or
  `~` statements. An empty body is a syntax error. The last statement is the result. No new
  statement kind is needed.
- **The `~` rules are checked by `DefinitionValidator`, not by the grammar.** A grammar-level ban
  would give ANTLR messages like "extraneous input '~'". The validator can say
  `"~ is not allowed in function noisyRate (line 3); use model for a generative definition"`.
  This mirrors how `visitStoch_relation` already rejects `~` in the data block.
- **The `data {}` / `model {}` block rules are unchanged**: `structured_input`, `datablock` and
  `modelblock` are identical in the proposed grammar, and the diff does not touch them. The only change
  around them is at the top level: `definition_list?` before them and `';'* EOF` after them.
- **The naming rule (section 4.4) is also checked by the validator, not the grammar.** The
  grammar would need two kinds of name token (capital and small first letter) in place of the one
  `NAME`. That would change every rule that uses `NAME`, which puts requirement 3 at risk. The
  validator can also give a clearer error, e.g.
  `"model name truncatedDist must start with a capital letter, e.g. TruncatedDist"`.
- **`';'* EOF` is new on `input`.** `EOF` means "the parse must reach the end of the script".
  Without it, ANTLR stops at the first statement that does not fit the grammar and **silently
  ignores the rest of the script, with no error**. Example, checked with today's `slphy`:
  ```
  model {
    a ~ Normal(mean=0.0, sd=1.0);
  }
  b = a + 1.0;      // not allowed after the model block
  ```
  Today, this runs with no error or warning, and the log has only `a`: `b` has vanished. With `EOF`,
  it is a syntax error, `4:0 mismatched input 'b' expecting {<EOF>, ';'}`. The same happens to a
  definition placed after a statement (`invalid/definitionAfterStatement.lphy`).
  `';'*` allows any number of `;` just before the end. It is needed because
  `LPhyParserAction.parse` appends `;` to any script that does not end in one. So a script ending
  in `}` reaches the parser as `… } ;`, and one ending in `};` plus a newline as `… }; ;`. Neither
  may be an error. (An earlier prototype used `';'?`, which made the second case an error, a
  regression found by the special-case check in section 3.6.)
- The parser rule named `function` (a call) keeps its name, and the token is `FUNCTION`. ANTLR keeps
  lexer and parser names apart, so `FunctionContext` is unchanged.
- **One new reserved word: `function`.** No `.lphy` file in this repo uses it as a name, and no
  built-in parameter has that name. Extension repos (phylonco, LPhyBEAST examples, the tutorials repo)
  must be searched before release.
- Regenerate with **ANTLR 4.13.1**, the version in the header of the committed `LPhyParser.java`:
  `java -jar ~/.m2/repository/org/antlr/antlr4/4.13.1/antlr4-4.13.1-complete.jar -visitor -package lphy.core.parser.antlr LPhy.g4`.
  The generated files are committed, so commit them with the `.g4`.
- The Studio console wraps the typed text as `data {…}` or `model {…}` before parsing (section 3.6),
  so a definition typed there would be a syntax error inside the block. First version: before
  wrapping, detect text starting with `model Name(` or `function name(`, and say that definitions
  are loaded from files only.

### 3.3 Verified backward compatibility (requirement 3), 2026-12-16
The harness generated the old and new parsers into packages `oldg` / `newg`, and parsed all 141
`.lphy` files under `examples/`, `tutorials/`, `lphy/src`, `lphy-base/src`, `lphy-studio/src` and
`lphy-phylospec`, after appending `;` as `LPhyParserAction.parse` does:
- **141/141 give the same parse tree under `structured_input`** (`SameBody.java`).
- 140/141 have no syntax errors under either grammar. `examples/macro/MacroLanguage.lphy` already
  fails under the old grammar: its `{{…}}` macros are expanded by `MacroProcessor` before parsing
  in real use. The new grammar adds one more error at its end. Re-check after `MacroProcessor` in
  the real test (7, test 1).
- New examples: all valid ones parse fully; the 8 `kind=syntax` invalid examples fail on their
  stated line; the other invalid examples parse, because their errors are semantic and caught by
  the validator or at the call (`CheckInvalid.java`: 42/42).

To re-run: in a scratch dir, copy the current `.g4` into `old/`, and the proposed one (made with
`patch -o`, see the file list at the top) into `new/`. Generate
each with `-visitor -package oldg|newg -o src/oldg|src/newg`. Then `javac` with the ANTLR complete
jar, and run `java Compare compat <dirs…>`, `java SameBody <dirs…>`, `java Special`,
`java Compare new <dir>` or `java CheckInvalid <invalid dir>`.

### 3.4 Scripts without `data {}` / `model {}` blocks
LPhy allows a simple script with no blocks at all. Checked with the prototype grammar
(`Tree.java` prints the top of each parse tree):

- **How such a script is parsed today, and still is.** It does **not** go through the `free_lines`
  rule. `structured_input` matches it first, through the keyword-less alternatives
  `datablock: … | determ_relation_list` and `modelblock: … | relation_list`. The leading `=`
  statements become an implicit data block, and everything from the first `~` an implicit model
  block. E.g. `n = 16; θ ~ LogNormal(…); ψ ~ Coalescent(…)` gives
  `structured_input(data=true, model=true)`. `free_lines` is effectively never chosen. This is
  existing behaviour, and the grammar change does not alter it.
- **So definitions combine with a block-free script exactly as with explicit blocks.** The
  definitions come first, then the statements are parsed as today:

  | Script | Parse result (prototype) | Verdict |
  |---|---|---|
  | definitions, then statements (`k80FunctionNoBlocks.lphy`) | `definition_list structured_input(model=true) EOF` | allowed |
  | definitions, then `n = 16;` then `~` statements | `definition_list structured_input(data=true, model=true) EOF` | allowed; `n` goes to the implicit data block, as today |
  | definitions, then only `data { y = twice(x=3.0); }` | `definition_list structured_input(data=true) EOF` | allowed: a `function` may be called in the data block, but a `model` may not, because `~` is not allowed there |
  | definitions only, no statements (`definitionsOnly.lphy`) | `definition_list structured_input(empty) EOF` | allowed: a library file, for a future `import` |
  | a statement, then a definition (`invalid/definitionAfterStatement.lphy`) | syntax error at the definition | error |
  | definitions, statements, more definitions (`invalid/definitionBetweenStatements.lphy`) | syntax error at the second group of definitions | error |
  | empty file, or comments only | `structured_input(empty) EOF` | allowed, as today |

- **Why definitions are not allowed between statements, even without blocks.** Allowing it would
  mean adding definitions to `relation_list`. That is the rule inside the `model {}` block, so the
  block would change, which must not happen. One rule ("definitions first") is also simpler to
  explain and to report. This is exactly where `EOF` matters: without it, both error cases above
  would **silently drop** the definition and everything after it.
- **Error message**: ANTLR says `no viable alternative at input '… function'`.
  `LPhyBaseErrorListener` should turn it into
  `"line 5: definitions (model/function) must come before any statement, data {} or model {} block"`
  when the offending token is `FUNCTION`, or `MODEL` followed by `NAME`.
- **Where scripts come from**: `slphy` and Studio both read the whole file, run `MacroProcessor`,
  and parse the result in one call (`LPhyParserDictionary.source`). So definitions in a file work
  in both. Only the Studio console differs: it wraps typed text in a block (sections 3.2 and 3.6).
- **Studio after loading**: Studio rebuilds the console text from the dictionary with `CodeBuilder`
  (`GraphicalModelPanel.addLinesToConsole`). In the first version, that text shows the
  **expansion** (`D1_kappa ~ …`, `D1 ~ PhyloCTMC(…)`), not the definitions. Because ids use `_`
  (section 5), that text is still valid LPhy. This matters twice: after a data change, the console
  re-parses that text as `"model {\n" + modelLines + "\n}"`
  (`StudioConsoleInterpreter.interpretInput`). That works because the text is plain LPhy and needs
  no definitions. Writing back the definitions is phase 2 (`DefinitionCallRecord`).

### 3.5 Documentation of the `EOF` change (required by the Q7 decision)
`EOF` changes behaviour for users: a script whose tail used to be silently ignored now fails. So
the implementation PR must ship this documentation:
1. **Grammar comments**: done in the proposed grammar (`grammar-prototype/LPhy.g4.diff`). The `input` rule explains the
   order of a script, why `EOF` is there (with the `b = a + 1.0;` example), and why `';'*` is there.
2. **User documentation**: `lphy2/docs-draft/language_specification-script-structure.md` is a
   ready-to-apply draft for `language_specification.md` (repo root). It covers:
   - a "Script structure" section, which replaces the "Structured Input" paragraph of "Syntax";
   - "The whole script must be valid", with a **"Changed in …"** note, the example before and after
     the fix, and a table of common mistakes and their errors;
   - a "User-defined models and functions" section, including "the last statement is the result";
   - a new Keywords line (`function` is reserved).
3. **Error messages** must say what to do, not only what ANTLR expected (`LPhyBaseErrorListener`).
   For a definition in the wrong place:
   `"definitions (model/function) must come before any statement, data {} or model {} block"`.
   For any other text after the end of the script:
   `"line N: unexpected 'b' after the end of the model block; statements must be inside data {} or model {}"`.
4. **Release notes**: one entry under "Changed": "LPhy now reports an error for any text it
   cannot parse. Earlier versions silently ignored the rest of the script from that point. See
   *The whole script must be valid* in the language specification."
5. **Test**: the documented example (a statement after the model block) asserts both the error and
   its line number (section 7, test 1). Verified with the prototype: a statement after `model {}`,
   `data {}` after `model {}`, and a second `model {}` block are each silently ignored by today's
   grammar, and with `EOF` give an error at line 4. All three go in the test, and are listed in the
   user documentation.

Note: `language_specification.md`, "Operator Precedence and Associativity", was updated on
2026-12-16 (not committed). It describes the **correct** order, which is the target for #608:
calls, `.` and `[]` first, then `**` (right-associative), then unary `- + !`, then `* / %`, then
`+ -`, then the relational operators, then `== !=`, then `&&`, then `||`; `=` and `~` are not
expression operators; plus a table of worked examples. A minus sign directly before a number is part of
the number (`-2 ** 2` = `(-2) ** 2` = 4, checked with `slphy`), while before a variable it is the
unary operator (`-a ** 2` = `-(a ** 2)`). A "Known issue" note says current releases do
not follow this order and unary minus and `!` are broken (#608), with the bracket workaround.
Remove the note when #608 is fixed.

### 3.6 Special cases that earlier LPhy allowed (checked 2026-12-16)
`grammar-prototype/Special.java` parses 40 special cases with the current grammar and the
proposed one. For each, it compares the errors and the parse tree under `structured_input`.

Where the parser is fed text today (all checked):
- `slphy`, Studio "open file", `Sampler`: the whole file, after `MacroProcessor`
  (`LPhyParserDictionary.source`).
- Studio console (`StudioConsoleInterpreter.interpretInput`): the typed text wrapped as
  `"data {\n" + input + "}"` or `"model {\n" + input + "}"`. After a data change, it also re-parses
  `"model {\n" + modelLines + "\n}"`.
- Studio code display, narrative and colorizers (`DataModelCodeColorizer`, `LineCodeColorizer`,
  `DataModelToHTML`, `DataModelToLaTeX`): `CanonicalCodeBuilder` output or the console text.
  These visitors do not override `visitInput`, so the extra `;`/`EOF` children of `input` are
  visited by the default code and ignored. `LPhyCodeLabel` is never constructed (dead code).
- `LPhyBaseErrorListener` throws `SimulatorParsingException` on any syntax error. So once `EOF`
  is required, a tail that used to be ignored now stops the parse, as intended.

| Case | Today | Proposed |
|---|---|---|
| console: one statement without `;` (`x = 1.0`) | ok | ok, same tree |
| console text wrapped as `data {…}` / `model {…}` | ok | ok, same tree |
| several statements on one line (inline code) | ok | ok, same tree |
| a whole script on one line, with blocks | ok | ok, same tree |
| no blocks: `=` then `~`; `~` then `=`; only `=` | ok | ok, same tree |
| only `data {}`; only `model {}`; empty blocks | ok | ok, same tree |
| `data {}` then statements without `model {` | ok | ok, same tree |
| statements then `model {}` | ok | ok, same tree |
| ends with `};`; ends with `;;` | ok | ok, same tree |
| **ends with `};` and a newline** | ok (the appended `;` is ignored) | ok, same tree, **with `';'*`**; an error with `';'?` |
| trailing `//` or `/* */` comment | ok | ok, same tree |
| empty file, whitespace only, comments only | ok | ok |
| Windows line endings | ok | ok, same tree |
| names starting with a keyword (`functionRate`, `modelRate`, `dataSize`, `function_1`) | ok | ok, same tree: the lexer takes the longest match, so these stay `NAME` |
| keywords inside strings | ok | ok, same tree |
| Greek/unicode names, method calls, indexing, ranges, `x[0] = …`, maps, unnamed arguments, `replicates`, vector arguments | ok | ok, same tree |
| statement without `;` followed by a comment; console text with a missing `;` | error | error, same message |
| raw macro `{{n = 10}}` (not expanded) | error | error (`MacroProcessor` expands it before parsing in real use) |
| REPL command `?help` | error | error (`REPL.parse` handles `?` before parsing) |
| missing closing `}` | error | error |
| **statement after `model {}`; `data {}` after `model {}`; a second `model {}`; a stray `}`** | **ok, but the rest of the script is silently ignored** | **error at that line** (intended, section 3.5) |
| **`function` as a variable name** | ok | **error**: the one new reserved word |

So the only differences from today are the two intended ones in bold: the silently ignored tails,
and the new reserved word. Both are in the user documentation (section 3.5).

## 4. Semantics: expand at parse time

As in the issue, a call is expanded inline into ordinary LPhy values. So simulation, logging,
data clamping, LPhyBEAST and the PhyloSpec exporter only ever see built-in generators.

### 4.1 Summary

| | `function` | `model` |
|---|---|---|
| name | first letter small: `myFunc` (section 4.4) | first letter capital: `TruncatedDist` (section 4.4) |
| parameters | any number, also none | **at least one** |
| `~` in body | error | **at least one required** (Q1) |
| result | the last statement (`=`) | the last statement: `~` (case a) or `=` (case b), section 4.2 |
| called from | any expression (`Q=myK80(kappa=κ)`), or the right of `=` | only the right of `~`: `x ~ M(...)` |
| other body variables | **no id**: anonymous values, like an inline `hky(...)` argument (section 5) | named `<caller>_<local>`, put in the dictionary, logged |

Rules:
- **Closed scope**: a body sees its parameters, its own variables and the names of known
  generators, and nothing else. An unknown name is an error, with no fallback to the global dictionary.
- **Body variables**: each is defined once, and only used after the statement that defines it.
  It may not have the same name as a parameter.
- **Every body variable must contribute to the result** (the last statement), directly or through
  other variables. Otherwise it is an error that names the variable and the result, and asks
  whether that variable was meant to be last. This is the safeguard for an implicit result: a
  statement added after the intended result by mistake would otherwise silently become the result.
  (It also means a model cannot have dangling latents; the multi-output TODO in section 11 may
  relax this.)
- **The result must be a plain variable**, not an indexed one (`x[0] ~ …`).
- **A `model` needs at least one parameter.** A call `x ~ Prior()` is a syntax error in the current
  grammar (`distribution: NAME '(' expression_list ')'` needs one argument or more), and that rule
  is part of the `model {}` block, which must not change. A `function` may have no parameters,
  because `function` calls already allow `()`.
- **Arguments are bound by reference** to the caller's `Value` objects, so graph edges link straight to
  the caller's nodes. Defaults are evaluated in the definition scope at call time.
- **Arguments of user definitions are named** (`twice(x=3.0)`, not `twice(3.0)`), and each is given
  once. An unknown or missing argument is an error at the call site, naming the definition.
- **No recursion**, direct or indirect. A call graph is built from the call names in each body, and a
  cycle is an error.
- **A name may not clash** with a built-in generator (the `LoaderManager` dictionaries), a univariate
  function (`LoaderManager.getUnivarfunctions()`) or another definition. The error points at the definition.
- **`replicates` / vectorised calls on a definition are an error** in the first version (TODO, section 11).
- **Names follow the LPhy convention**: see section 4.4.
- **A `model` calling another `model`**: in the body, `siteRates ~ GammaSiteRates(L=L)` in a model
  called by `D1` creates `D1_siteRates` (the result of `GammaSiteRates`) and its other variables
  with the full prefix, `D1_siteRates_shape` (`nestedModels.lphy`). When that call is the **last**
  statement (`y ~ Inner(...)`), the inner result takes the caller's id `x`, and the inner variables
  are named `x_<local>`, the same prefix as the outer model's own variables. A variable with the
  same name in both definitions gives an id clash, which is an error naming both definitions
  (`invalid/resultModelIdClash.lphy`).
- **Id clash vs data clamp**: when an expansion creates an id (`D1_kappa`) that is already in the
  **data** dictionary, that is data clamping, which is allowed (`clampInternalLatent.lphy`). When the id
  is already in the **model** dictionary, it is an id clash, which is an error (`invalid/prefixClash.lphy`).

### 4.2 The result: case (a) and case (b)

The kind of result is found **statically**, from the definition alone: it is the operator of the
last statement.
- **Case (a), the last statement uses `~`**, e.g. `alignment ~ PhyloCTMC(...)`.
  - Expansion gives that statement the caller's id, so `D1 ~ HKYGammaAlignment(...)` becomes
    `D1 ~ PhyloCTMC(...)`. `D1` is an ordinary `RandomVariable`, exactly as if the script had said it.
  - In the graph, `D1`'s generator is that distribution. The other `~` variables of the body are its
    ancestors (latent parents).
  - Joint density: p(x | latents) · p(latents). This is the same as the hand-expanded script, so
    inference needs nothing new.
  - **`D1` can be clamped as data**: `D1` in `data {}` makes it observed, through the existing code
    path. The statement simply has the id `D1`, so `visitStoch_relation` finds it in the data dictionary.
- **Case (b), the last statement uses `=`**, e.g. `x = y + offset;` or `x = mean + (sd * probit(u));`.
  - Expansion gives that statement the caller's id: `rootAge ~ OffsetGamma(...)` becomes
    `rootAge_y ~ Gamma(...); rootAge = rootAge_y + 10.0;`. So `rootAge` is a **deterministic node**,
    a transform of the latent random variables, although the call site uses `~`.
  - Simulation: correct. `rootAge` has exactly the intended distribution, e.g. inverse-CDF sampling
    gives the exact truncated distribution.
  - Inference: the sampler works on the latent `rootAge_y`, not on `rootAge` (a non-centred
    parameterisation). The prior induced on `rootAge` is the intended one. LPhyBEAST must support the
    expression nodes used (`phi`, `probit`, arithmetic); this still needs checking.
  - **`rootAge` cannot be clamped as data.** Observing it would need its density, which LPhy does not
    have for a deterministic node; it would need the inverse transform and a Jacobian. The error
    comes at the call site, when the caller's variable is in `data {}` and the definition is case
    (b), e.g. `"rootAge is calculated from latent variables in OffsetGamma and cannot be given as data"`
    (`invalid/clampTransformed.lphy`).
  - The narrative/equation shows `rootAge = rootAge_y + 10.0` rather than `rootAge ~ D`.
- **Functions**: the last statement (always `=`) is the value of the call. Used as `y = f(...)`, the
  value gets the id `y`. Used inline (`Q=myK80(kappa=κ)`), it stays anonymous.
- The local name of the result (`alignment`, `x`, `Q`) never appears in the expansion. It is there
  for readability, and for the narrative of the definition.

### 4.3 The definition's rules do not depend on the call's inputs
This is a design rule:
- `DefinitionValidator` checks a definition **once**, after collecting it and before any call is
  evaluated. Its checks: the naming rule (section 4.4), the `~` rule (Q1), the result rules (last
  statement, contribution, plain variable), parameters, body variables, closed scope and recursion.
  Nothing it checks reads argument values or the data block.
- **Argument values** (constants, random variables, vectors) never change which rules apply or
  whether the result is case (a) or (b). They only flow into the expanded nodes.
- **Data clamping** never changes the definition either. It is checked at the **call site**:
  - case (a): the existing clamping code;
  - case (b): an error at the call site;
  - internal latents: allowed through the data dictionary (section 4.1, "Id clash vs data clamp").

  Two calls of the same definition, one clamped and one not, expand from the same validated
  definition.

### 4.4 Naming rule for definitions (corrected requirements 1 and 2)
Scope: **user definitions only**. The `model {}` block is unaffected: it has no name, and it is
parsed and visited exactly as today (`visitModelblock` is not changed).
- `model Name(...)`: the first character of `Name` must be an upper-case letter
  (`Character.isUpperCase(name.codePointAt(0))`, so Greek capitals such as `Θ` are fine).
- `function name(...)`: the first character must be a lower-case letter (`Character.isLowerCase`).
- Anything else is an error, including a name starting with `_` or `$`, which are neither. The error
  points at the definition and suggests the corrected name.
- The rule applies to **user definitions only**. Built-in generators do not all follow it. As
  registered on 2026-12-16, `bSiteRates` and `sample` are lower-case generative distributions,
  and `AutoCorrelatedClock`, `Cons_Exp_ConsPopFunc` and `ExpansionPopFunc` are upper-case
  functions. So:
  - **The parser never infers the kind from the case of a name.** Calls are resolved by looking the
    name up in the `DefinitionRegistry` and the `LoaderManager` dictionaries.
  - The clash check covers all built-ins, whatever their case, against both dictionaries.
- Why the rule helps: a reader can tell a call to a distribution (`D ~ HKYGammaAlignment(...)`)
  from a function call (`Q=myK80(...)`) at a glance, and user definitions look like the built-ins
  in the generator list, the narrative and LPhy Studio.

## 5. Ids of values created by an expansion (Q4)

An **id** is the name under which a `Value` is stored in the parser dictionary. It is also the log
column, the node label in Studio and the graphical model, and the id LPhyBEAST gives the BEAST object.
`RandomVariable`s need an id, so they can be logged, operated on and clamped. Values that only
feed other values can be anonymous: inline calls like `Q=hky(kappa=κ, …)` already create anonymous
values today.

- **The result takes the caller's id**: `D1 ~ HKYGammaAlignment(...)` makes the last statement
  `D1 ~ PhyloCTMC(...)`, not `D1_alignment`.
- **Function variables: no id.** A `function` has no `~`, so its other variables are plain
  deterministic intermediates. They stay anonymous and are not put in the dictionary. A variable
  used twice in the body is one shared anonymous node.
- **Model variables: id = `<callerVar>_<localVar>`**, e.g. `D1_kappa`, `D1_siteRates`. For nested
  calls, `inner ~ Other(...)` in a model called by `D` gives `D_inner` and `D_inner_kappa`.
  Example: `nestedModels.lphy` gives `D1_siteRates_shape`; its expanded twin runs in today's `slphy`.
  In the log, this sits next to the vector-element columns `D1_siteRates_0`, `D1_siteRates_1`, ….
  They cannot be confused: element suffixes are digits, and LPhy names cannot start with a digit.
  - Why not `<modelName>…` (`HKYGammaAlignment_kappa`)? It is not unique when the model is called
    twice (`D1` and `D2` would both create it). The caller's variable is unique, because it is a
    dictionary key. The model name is kept as metadata on the expansion (`DefinitionCallRecord`),
    for the narrative and Studio grouping.

  **`D1_kappa` versus `D1.kappa`: `_` is chosen.**

  | | `D1_kappa` | `D1.kappa` |
  |---|---|---|
  | The expanded script is valid LPhy | **yes**: verified with `slphy` (`*.expanded.lphy`), so an expansion can be printed, copied and run | no: `NAME` cannot contain `.` |
  | Clamp an internal latent in `data {}` (`D1_kappa = 2.0;`), or use it in a later expression | **works today** (`clampInternalLatent.expanded.lphy` logs `D1_kappa = 3.0`) | needs a grammar extension for qualified names, close to `methodCall` |
  | Downstream (log columns, LPhyBEAST ids, BEAST XML, LaTeX narrative, `slphy -No`) | **unchanged**: these names already exist today | to check. BEAST ids already use `.` in their own way (e.g. `kappa.s:D1`), which could be confusing |
  | Equivalence test against the hand expansion | ids compare directly | needs mapping `.` to `_` |
  | Matches current naming (`D1_freq_0` for vector elements) and the issue's verified expansion | yes | no |
  | Clash with a name the user wrote | possible: an **error at expansion** if in the model dictionary, a clamp if in the data dictionary | impossible |
  | Ambiguous splits (caller `a_b` with local `c`, or caller `a` with local `b_c`) | possible, but both give `a_b_c`, so the clash check catches it | impossible |

  `_` wins on the main criterion: it fits the current code and tools with no change, and the
  expansion stays plain LPhy. The only advantage of `.` (no clashes) is covered by one error
  check. Grouping the variables of one call, for display, comes from `DefinitionCallRecord`, not
  from the id text.
  - The clash check: when expansion would `put` an id that already exists in the **model**
    dictionary, it is an error naming the call and the definition, e.g.
    `"D1 ~ K(...) creates D1_kappa, which is already defined in the model (line 7)"`.
  - Vector elements keep the current suffix in the log: `D1_siteRates_0`.

## 6. Classes

New package `lphy.core.parser.definition` (module `lphy`):

| Class | Role |
|---|---|
| `UserDefinition` (abstract) | Holds the name, `Kind {MODEL, FUNCTION}`, `List<DefinitionParam>`, the body `Relation_listContext`, the result statement (its last relation), `ResultKind {RANDOM, CALCULATED}` (case a / b, set by the validator; always `CALCULATED` for a function) and the source line. Immutable after validation. |
| `ModelDefinition`, `FunctionDefinition` | Subclasses for kind-specific checks and expansion. They could become one class plus the enum if they stay thin. |
| `DefinitionParam` | A name and an optional default `ExpressionContext`. |
| `DefinitionRegistry` | One per parser dictionary: `Map<String, UserDefinition>`. `register()` checks for clashes with `LoaderManager` and with existing definitions; also `clear()`. |
| `DefinitionCollector` | First pass: visits only `definition_list`, builds the `UserDefinition`s and registers them. Evaluates nothing. |
| `DefinitionValidator` | Static checks after collecting, before any evaluation (section 4.3): the naming rule; the `~` rules (a model needs ≥1 `~`, a function has none); a model has ≥1 parameter; duplicate params; required-after-optional params; defaults use only constants and earlier params; body variables defined once, before use, not named like a param; every body variable contributes to the result; the result is a plain variable; recursion (call graph); closed scope (every `NAME` in a body is a param, an earlier variable or a known generator); a function does not call a model. It throws `SimulatorParsingException` with the definition's ctx, for line numbers. |
| `DefinitionScope` | The runtime scope of one call. It holds `idPrefix` (`"D1_"` for a model, `null` for a function, meaning anonymous), the caller id (given to the result statement), `Map<String,Value> bindings` (params and body variables) and `parent` (for nested prefixes). |
| `DefinitionExpander` | Given a definition, the caller id and the argument map: checks the arguments, pushes a scope, visits the body with the existing `LPhyASTVisitor` (the last statement under the caller id), and pops the scope. Gives back the caller's `RandomVariable` (case a), or its `Value` (function, or case b). |
| `DefinitionCallRecord` (phase 2) | Records which values came from which call, and of which definition. `CodeBuilder` uses it to write back the definitions and calls instead of the expansion, and Studio to group the nodes. |

Changes to current classes. They are small, and nothing changes when a script has no definitions:

| Class | Change |
|---|---|
| `LPhy.g4` + generated files | Section 3. |
| `LPhyListenerImpl` | `visitDatablock`, `visitModelblock` and `visitFree_lines` are **not changed**. `visitInput`: run `DefinitionCollector` and `DefinitionValidator` on `definition_list`, then visit the rest. `visitDefinition`: give back `null` (a definition is never evaluated directly). Keep a `Deque<DefinitionScope>`. The private `get/put/containsKey` use the top scope when there is one, and the dictionary otherwise. In a model scope, `put` also stores into the dictionary under `idPrefix + id`, except for the result statement, which uses the caller id. `visitDeterm_relation`: inside a scope, use the scope's `put` instead of `Var.assign`, which writes to the dictionary directly. `visitStoch_relation`: if the distribution name is a registered `model`, call the expander with the var id. The result statement then goes through the existing sample/clamp code under the caller id (case a); for case (b), clamping is an error. Inside a function scope, reject `~` (defensive; the validator catches it first). `visitFunction`: look up the registry **before** `LoaderManager`; a `model` name here is an error: "model X can only be used on the right of ~". |
| `LPhyParserDictionary` (interface) | Add `DefinitionRegistry getDefinitionRegistry()`. `clear()` also clears it. `REPL` holds the instance. |
| `LPhyParserAction.parse` | No change: the appended `;` is absorbed by `';'* EOF`. |
| `LPhyBaseErrorListener` | Friendlier messages for an empty body, a definition in the wrong place, and `function` used as a name. (The naming and result rules are the validator's job.) |
| Studio console (`StudioConsoleInterpreter`) | Before wrapping the typed text in `data {…}` / `model {…}`, reject a definition with the "files only" message (section 3.2). Nothing else changes. |
| `CodeBuilder` / narrative | Phase 2 (issue open questions 6 and 7). |

Order of work:
1. Grammar.
2. `GrammarBackwardCompatTest`.
3. Registry, collector and validator (purely static, so fully testable without sampling).
4. The expander for `function`.
5. The expander for `model`, case (a).
6. Case (b).
7. Studio and `CodeBuilder`.

## 7. Tests (requirement 5)

Put them in `lphy-base` tests, next to `LPhyExamplesTest`, because they need the built-in generators.
Move the scripts from `lphy2/definition-examples/` into test resources.

1. **Backward compatibility**: `GrammarBackwardCompatTest`.
   - Make the 40 cases of `grammar-prototype/Special.java` (section 3.6) permanent JUnit cases,
     each with its expected result.
   - Parse every `.lphy` under `examples/` and `tutorials/` (after `MacroProcessor`) with a listener
     that throws on syntax errors. Assert no errors, full consumption (`EOF`) and
     `input().definition_list() == null`. The existing seeded `LPhyExamplesTest` must also still
     pass unchanged, so values are the same as before.
   - Assert that a script with only `data {}` / `model {}` blocks gives the same parse tree below
     `structured_input` as the current grammar (`SameBody.java`, made permanent).
   - A script with definitions **and** a `model {}` block whose variables have lower-case names, or
     are named like a parameter of a definition: the block is unaffected by the definitions (no
     naming rule, no prefixing, no closed scope).
   - **Scripts without blocks** (section 3.4): `k80FunctionNoBlocks.lphy` and `definitionsOnly.lphy`
     parse. A block-free script with leading `=` statements still gives
     `structured_input(data=true, model=true)` after a `definition_list`. Definitions followed by
     `data {}` only can call a `function` in the block. An empty or comment-only file parses.
   - **`EOF`**: the documented example `model { a ~ Normal(...); } b = a + 1.0;` gives a syntax
     error at line 4, using the user-facing message of section 3.5.
2. **Reserved word**: `function = 1;` gives a clear syntax error (`invalid/reservedFunctionName.lphy`).
3. **Invalid examples** (`definition-examples/invalid/`, 42 files): one JUnit test, parametrised
   over the files. Each file has **exactly one defect** and a first line in a fixed format:
   `// EXPECT-ERROR kind=<syntax|definition|call> line=<N>: <message>`. The test checks the
   exception type for the kind, the line, and that the message contains the text after the colon
   (or a stable key phrase of it). `CheckInvalid.java` already checks that every `kind=syntax` file
   fails at its stated line under the prototype grammar, and that every other file parses: 42/42.
   The catalogue is in section 7.1.
4. **Boundary cases for the naming rule**, not separate files: a Greek capital (`model Θprior`) is
   accepted; `$` is rejected like `_`; a user `function` named like a lower-case built-in distribution
   (`sample`) is rejected as a clash.
5. **Equivalence (seeded)**: the four valid examples with a hand-expanded twin (`*.expanded.lphy`:
   `hkyGammaPartitions`, `nestedModels`, `truncatedOffset`, `clampInternalLatent`). With the
   same seed, each pair must give identical values for every id. This covers prefixing, the result taking
   the caller's id, defaults, argument binding and nested calls (`nestedModels.lphy`).
6. **Function variables have no id**: after `y = f(x)`, the dictionary has `y` and nothing else new.
7. **Graph wiring**: the caller's argument `Value` is the same object as the internal generator's
   input, so resampling `ψ` changes `D1`.
8. **Data clamping**: `D1` clamped in `data {}` (case a) is observed; an internal latent clamped
   by its expanded name (`clampInternalLatent.lphy`) is observed; clamping a case (b) variable throws.
9. **Logging**: internal latents (`D1_kappa`, `D1_freq_0`, …) appear in the log; the result's local
   name (`alignment`) does not.
10. **Truncated/Offset sanity**: 5,000 seeded draws of each example distribution all fall inside the
    bounds, with the sample mean within tolerance of the analytical mean (values in section 8).
11. **Definition rules are independent of inputs** (section 4.3): the same definition called with a
    constant argument and with a random-variable argument passes the same validation, and gives the
    same result kind.
12. **Studio console**: a definition typed in the console gives the "files only" message.

### 7.1 Catalogue of invalid examples (one defect each)

| Kind | Raised by | Files |
|---|---|---|
| `syntax` (8) | the grammar, via `LPhyBaseErrorListener` (friendlier messages, section 3.5) | `emptyBody`, `reservedFunctionName`, `definitionAfterStatement`, `definitionBetweenStatements`, `definitionInsideBlock`, `nestedDefinition`, `definitionWithoutParentheses`, `modelInDataBlock` (an existing grammar rule) |
| `definition` (22) | `DefinitionValidator`, before anything runs | naming: `modelLowerCaseName`, `functionUpperCaseName`, `nameStartsWithUnderscore`; `~` rules: `tildeInFunction`, `modelNotStochastic`; parameters: `modelWithoutParameters`, `duplicateParam`, `requiredAfterOptional`, `defaultUsesLaterParam`; body: `localShadowsParam`, `localDefinedTwice`, `useBeforeDefinition`, `closedScope`, `unknownGenerator`, `functionCallsModel`; result: `statementAfterResult`, `resultIndexed`; recursion: `directRecursion`, `indirectRecursion`; names: `clashBuiltin`, `clashBuiltinFunction`, `clashDefinitions` |
| `call` (12) | `DefinitionExpander` / `LPhyListenerImpl`, where a definition is used | arguments: `missingArgument`, `unknownArgument`, `duplicateArgument`, `unnamedArguments`, `replicatesOnDefinition`; wrong use: `modelInExpression`, `functionAfterTilde`, `indexedCaller`; ids and data: `prefixClash`, `resultModelIdClash`, `clampTransformed`; context: `argumentTypeError` (an error inside an expansion must name the definition and the call) |

Notes for when the tests are written:
- **One defect per file.** The parser stops at the first error, so only one can be tested per file.
  Earlier versions of these files mixed defects; they were split.
- **The `EXPECT-ERROR` header** makes the test data-driven: adding a case means adding a file.
- **Error context**: errors raised inside an expansion (e.g. a built-in rejecting an argument)
  should say "in K, called by D (line 6): …". Otherwise the user sees an error on a line of the
  definition, with no hint of which call caused it.
- **Warnings, not errors** (worth tests, not in the catalogue): an unused parameter.
- `prefixClash.lphy` once looked like a clash but was a valid clamp: its `D1_kappa = 3.0;` sat in a
  block-free script, so it fell into the implicit data block. It now sits in `model {}`, and the valid
  twin `clampInternalLatent.lphy` shows the clamp.
- `statementAfterResult` is the key test of the implicit result (Q9): `x ~ Normal(...)` followed by
  `sdLog = log(s);` makes `sdLog` the result, and `x` contributes nothing, so it is an error that
  asks whether `x` was meant to be last.

## 8. Truncated and Offset with existing LPhy

beast3 `OffsetReal(distribution, offset)` has density p(x − offset). `TruncatedReal(distribution,
lower, upper)` has density p(x) / (F(upper) − F(lower)) on [lower, upper]. In LPhy both can be built
by transformation, as case (b), with an `=` last statement:
- **Offset**: `y ~ D(...); x = y + offset;` works for any `D`. LogNormal already has `offset=`; the
  user-defined version works for every distribution.
- **Truncation by inverse CDF**: `u ~ Uniform(lower=F(a), upper=F(b)); x = F⁻¹(u);`.
  LPhy has the standard-normal CDF `phi` and its inverse `probit`, plus `exp`/`log`. So this is exact
  for Normal, LogNormal (truncate on the log scale) and Exponential (closed-form CDF). It is not
  possible in general: other distributions have no CDF or quantile function, and LPhy has no
  rejection loops.

**Verified on 2026-12-16** with the hand expansion `truncatedOffset.expanded.lphy` and the built
`slphy`: `lphy-studio/target/lphy-studio-1.8.1-SNAPSHOT/bin/slphy -r=5000 -seed=7 …`. Every draw was
inside its bounds. Means:

| Distribution | Sample mean | Expected |
|---|---|---|
| TruncatedNormal(0.001, 0.0005, [0, 0.002]) | 0.00100 | 0.001 |
| TruncatedExp(mean 5, [0, 20]) | 4.60 | 4.63 analytical |
| OffsetGamma(2, 1.5) + 10 | 13.02 | 13.0 |

Expression bugs found while checking are logged in **#608**, to fix later:
1. No arithmetic precedence: `a + 2 * 3` is evaluated as `(a + 2) * 3`.
2. Unary `-`/`+` on a non-literal is ignored: `-a` gives `a`.
3. `!x` throws a NullPointerException.

Until they are fixed, the examples use brackets (`mean + (sd * probit(u))`) and `0.0 - (…)`.
Fixing (1) can change the results of existing scripts.

An alternative, if truncated values need data clamping: Java `Truncated(distribution=…, lower, upper)` and
`Offset(...)` generators that take a distribution as an argument, like beast3. That needs
distribution-valued arguments, which LPhy does not have yet. Out of scope for now.

## 9. Example scripts (`lphy2/definition-examples/`)

| File | Shows |
|---|---|
| `k80Function.lphy` | `function` with an anonymous variable; its result `Q` used inline in an argument |
| `k80FunctionNoBlocks.lphy` | definitions followed by a script with no `data {}` / `model {}` blocks (section 3.4) |
| `definitionsOnly.lphy` | only definitions, no statements: a library file (section 3.4) |
| `hkyGammaPartitions.lphy` + `.expanded.lphy` | a `model` reused for two partitions; the result `alignment` becomes `D1` / `D2` |
| `nestedModels.lphy` + `.expanded.lphy` | a `model` calling another `model` in its body: `D1_siteRates_shape` |
| `truncatedOffset.lphy` + `.expanded.lphy` | `OffsetGamma`, `TruncatedNormal`, `TruncatedLogNormal`, `TruncatedExp` (case b: `=` last statement) |
| `clampInternalLatent.lphy` + `.expanded.lphy` | giving an internal latent as data (`D1_kappa` in `data {}`) |
| `skylineSmoothing.lphy` | the #245 example `SkylineCoalescentWithSmoothing` as a `model` (case a with latents) |
| `invalid/*.lphy` | 42 files, one defect each, with an `EXPECT-ERROR` header (section 7.1) |

All definition names in the valid examples follow the naming rule (section 4.4): `myK80`,
`HKYGammaAlignment`, `GammaSiteRates`, `OffsetGamma`, `TruncatedNormal`, `TruncatedLogNormal`,
`TruncatedExp`, `K`, `SkylineCoalescentWithSmoothing`. In every valid example, every body variable
contributes to the last statement.

All four `*.expanded.lphy` files run with today's `slphy`, and use the same `_` ids as the expansion.

## 10. Open questions
None at the moment.

## 11. TODO (later, not in the first version)
- **Multi-output `model`** (issue open question 11, Q5: not dropped). A sub-model with several
  results, e.g. for simulation studies:
  `yuleSims ~ YuleSimulation(n=[50,100,200,400], L=300, birthRate=25, replicates=100)`.
  It is to be built on the existing IID / vectorisation machinery (`lphy.core.vectorization`): calling a
  definition with a vector argument or `replicates` should expand once per element and wrap the
  results the way `VectorizedDistribution` / `IID` do. The naming of internal ids per replicate is to
  be decided, e.g. `yuleSims_0_kappa` or `yuleSims_kappa_0`. `replicates` always goes last. This may
  relax the "every body variable contributes to the result" rule.
- `replicates` and vectorised arguments on ordinary `model` / `function` calls (issue Q4).
- `import` and packages (the issue's Packages section).
- `CodeBuilder` writing definitions and calls back; Studio grouping; doc comments on definitions.
- Optional type annotations on parameters (issue Q3).
- Fix #608 before or alongside this work.

## 12. Progress log
- 2026-12-16:
  - Read #593, the grammar, `LPhyListenerImpl`, `REPL`, `LPhyParserAction`, and beast3 Truncated/Offset.
  - Wrote the design and the examples, and ran the expanded twins with `slphy`.
  - Found the expression bugs and filed #608. Corrected the operator-precedence section of
    `language_specification.md`, with a known-issue note pointing to #608.
  - Decisions Q1–Q9 (section 1). Removed person names from `lphy2/`.
  - Prototyped the grammar: 141/141 existing scripts give the same tree; `EOF` is safe; scripts
    without blocks are parsed by `structured_input` as an implicit data + model block, so definitions
    combine with them unchanged (section 3.4).
  - Checked 40 special cases that earlier LPhy allowed (section 3.6). Found and fixed a regression:
    `';'?` made a script ending in `};` plus a newline an error, so it is now `';'*`.
  - Q9: dropped the result keyword; the last statement is the result. Rewrote the grammar (one
    new reserved word, `function`), all examples, the docs draft and this design. Re-ran every
    check: 141/141 repo scripts same tree; special cases unchanged except the two intended changes;
    42/42 invalid examples match their headers.
  - Rebuilt `invalid/`: 42 files, one defect each, with `EXPECT-ERROR` headers. Rules added on the
    way: a `model` needs ≥1 parameter; body variables are defined once, before use, and must
    contribute to the result; the result is a plain variable; arguments are named and given once;
    an id in the data dictionary is a clamp, not a clash.
  - Kept only `LPhy.g4.diff` instead of a full copy of the proposed grammar, because the copy
    carried the licence header's person names. Removed the note about a result that copies a
    variable: such a last statement is an ordinary `=` result, with no special rule.
  - Final review: removed the leftover test strings written for the dropped keyword from
    `Special.java` (now 40 special cases); corrected `language_specification.md`, where `-2 ** 2` is
    `(-2) ** 2` = 4 because a minus sign before a number is part of the number (checked with `slphy`).
    Confirmed the result keyword is gone from every file; the only remaining uses of the word are the
    unchanged English text "return a boolean result" in the current grammar and specification.
  - Readiness review: cross-checked every file, section and count named in this doc and the docs
    draft; corrected test 5 (only four examples have twins); added the id-clash rule to the docs draft.
- Next:
  - Apply the grammar to `lphy/…/LPhy.g4`, regenerate with ANTLR 4.13.1, and write
    `GrammarBackwardCompatTest` first.
  - Then the registry, collector and validator, with tests 7.2–7.4.
