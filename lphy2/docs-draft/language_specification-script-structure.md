<!--
Draft for language_specification.md (repo root), to apply in the same PR that implements #593.
- Replace the "__Structured Input__" paragraph of the "## Syntax" section with the
  "Script structure" text below.
- Add "## User-defined models and functions" after "## Syntax".
- In "## Lexical Structure", replace the __Keywords__ line with the one at the end of this file.
Nothing here is true of LPhy until #593 is implemented.
-->

## Script structure

An LPhy script has up to three parts, which must come **in this order**:

1. **Definitions** (optional): user-defined models and functions, written with `model Name(...) {...}`
   and `function name(...) {...}`. See [User-defined models and functions](#user-defined-models-and-functions).
2. **The data and model blocks** (optional): `data { ... }` then `model { ... }`. A simple script may
   leave out the blocks and list its statements directly. LPhy then treats the leading `=`
   statements as the data block, and the rest, from the first `~` statement, as the model block.
3. **The end of the script.** Nothing may follow the model block, or the statements of a script
   without blocks.

```lphy
function myK80(kappa) {                    // 1. definitions
  Q = gtr(rates=[1.0, kappa, 1.0, 1.0, kappa, 1.0], freq=[0.25, 0.25, 0.25, 0.25]);
}
data {                                     // 2. data block
  L = 500;
}
model {                                    //    model block
  κ ~ LogNormal(meanlog=1.0, sdlog=0.5);
  ψ ~ Coalescent(theta=10.0, n=16);
  D ~ PhyloCTMC(tree=ψ, L=L, Q=myK80(kappa=κ));
}
```

The same script without blocks:

```lphy
function myK80(kappa) {
  Q = gtr(rates=[1.0, kappa, 1.0, 1.0, kappa, 1.0], freq=[0.25, 0.25, 0.25, 0.25]);
}
L = 500;
κ ~ LogNormal(meanlog=1.0, sdlog=0.5);
ψ ~ Coalescent(theta=10.0, n=16);
D ~ PhyloCTMC(tree=ψ, L=L, Q=myK80(kappa=κ));
```

### The whole script must be valid

LPhy reads the **whole** script. Anything that does not fit the structure above is a syntax error,
reported with its line number.

> **Changed in the release that adds user definitions (#593).** Earlier versions stopped reading
> at the first statement that did not fit, and **silently ignored the rest of the script**. A
> script that used to run may now report an error. That error points at lines that were never
> part of the model.

Example: a statement after the model block.

```lphy
model {
  a ~ Normal(mean=0.0, sd=1.0);
}
b = a + 1.0;
```

Earlier versions ran this with no error, but `b` was silently missing from the model and the log.
Now it is an error at line 4. To fix it, move the statement into the model block:

```lphy
model {
  a ~ Normal(mean=0.0, sd=1.0);
  b = a + 1.0;
}
```

Other common causes of this error:

| Mistake | Error | Fix |
|---|---|---|
| a definition after a statement or block | `definitions (model/function) must come before any statement, data {} or model {} block` | move all definitions to the top |
| definitions between statements, in a script without blocks | the same | move all definitions to the top |
| `data {}` after `model {}` | syntax error at `data` | put `data {}` first |
| a second `model {}` block | syntax error at the second `model` | merge the two blocks |

Earlier versions silently ignored all four of these: the misplaced definition, the `data {}`
block, or the second `model {}` block, together with everything after it, was simply left out.

Extra `;` after the last `}` (e.g. `};`) are accepted, as before.

`function` is now a reserved word. A script that uses it as a variable name must rename it.

## User-defined models and functions

Definitions let a script reuse a sub-model or a calculation under its own name, written only with
existing LPhy statements. **The last statement of a definition is its result.**

```lphy
model HKYGammaAlignment(tree, L, ncat=4) {
  kappa ~ LogNormal(meanlog=1.0, sdlog=0.5);
  freq ~ Dirichlet(conc=[2.0, 2.0, 2.0, 2.0]);
  shape ~ LogNormal(meanlog=0.0, sdlog=2.0);
  siteRates ~ DiscretizeGamma(shape=shape, ncat=ncat, replicates=L);
  alignment ~ PhyloCTMC(tree=tree, L=L, Q=hky(kappa=kappa, freq=freq), siteRates=siteRates);
}

model {
  ψ ~ Coalescent(theta=10.0, n=16);
  D1 ~ HKYGammaAlignment(tree=ψ, L=500);
  D2 ~ HKYGammaAlignment(tree=ψ, L=800);
}
```

Here `D1 ~ HKYGammaAlignment(tree=ψ, L=500)` works as if the script contained:

```lphy
D1_kappa ~ LogNormal(meanlog=1.0, sdlog=0.5);
D1_freq ~ Dirichlet(conc=[2.0, 2.0, 2.0, 2.0]);
D1_shape ~ LogNormal(meanlog=0.0, sdlog=2.0);
D1_siteRates ~ DiscretizeGamma(shape=D1_shape, ncat=4, replicates=500);
D1 ~ PhyloCTMC(tree=ψ, L=500, Q=hky(kappa=D1_kappa, freq=D1_freq), siteRates=D1_siteRates);
```

The result `alignment` becomes `D1`, and every other variable is named after the caller: `D1_kappa`,
`D1_freq`, and so on.

| | `model Name(...) { ... }` | `function name(...) { ... }` |
|---|---|---|
| What it defines | a generative distribution | a deterministic function |
| Name | starts with a capital letter: `TruncatedDist` | starts with a small letter: `myFunc` |
| Parameters | at least one | any number, also none |
| Body | statements, with **at least one** `~` | statements with **no** `~` (like the data block) |
| Result | the last statement | the last statement |
| Used as | the right-hand side of `~`: `x ~ Name(...)` | inside any expression: `y = myFunc(...)`, `Q=myFunc(...)` |
| Other variables in the body | named after the caller: `D1_kappa`, `D1_freq`. Logged, and can be given as data. | not named, not logged |

### The result decides what the caller's variable is
- **Last statement with `~`**, e.g. `alignment ~ PhyloCTMC(...)`: the caller's variable is a random
  variable drawn from that distribution, and it **can** be given as data.
- **Last statement with `=`**, e.g. `x = y + offset`: the caller's variable is calculated from the
  random variables in the body, and it **cannot** be given as data.

```lphy
model OffsetGamma(shape, scale, offset) {
  y ~ Gamma(shape=shape, scale=scale);
  x = y + offset;                          // result: calculated from y
}
model {
  rootAge ~ OffsetGamma(shape=2.0, scale=1.5, offset=10.0);   // rootAge = rootAge_y + 10.0
}
```

### Rules
- **A definition is not the model block.** `model Name(...) {...}` defines a model; the
  `model { ... }` block is the script's model. The definition rules do not apply to the model
  block, and the model block works as before.
- **Every variable in a body must contribute to the result**, directly or through other variables.
  A variable that the last statement does not depend on is an error. This catches a statement
  added after the intended result by mistake.
- **The result must be a plain variable**, not an element such as `x[0]`.
- **Each variable in a body is defined once**, before it is used, and cannot have the same name as
  a parameter.
- **Parameters** are written `name` or `name=default`. Parameters with a default come last.
  A default may use constants and the parameters before it, e.g. `model M(L, n=L*2)`.
  A call must give every parameter without a default, by name, once.
- **Closed scope**: a body can use only its parameters and its own variables, not the script's
  variables.
- **No recursion**: a definition cannot call itself, directly or through other definitions.
- **Names must be unique**: a definition cannot share its name with a built-in distribution or
  function, or with another definition.
- **A model calling another model**: `siteRates ~ GammaSiteRates(L=L)` in a model called by `D1`
  creates `D1_siteRates` (the result of `GammaSiteRates`) and the other variables of
  `GammaSiteRates`, e.g. `D1_siteRates_shape`.
- **Names created by a call must be new.** If the model block already defines `D1_kappa`,
  `D1 ~ HKYGammaAlignment(...)` is an error, because the call would create `D1_kappa` again. Defining
  `D1_kappa` in the data block is different: it gives that variable as data.
- **Definitions are read from script files.** They cannot be typed into the LPhy Studio console.
- `replicates` and vectorised arguments are not yet supported in calls to definitions.

<!-- Keywords line for "## Lexical Structure": -->
__Keywords__: `data`, `model` and `function` are reserved and cannot be used as names. `data` and
`model` start the data and model blocks; `model` and `function` also start user definitions.
